package com.techenglish.sync;

import com.techenglish.common.ApiException;
import com.techenglish.identity.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;

/**
 * Android 离线同步接口。数据面（pull/push）与词库文件下发都要求登录；
 * 客户端把同步时间戳存本地做增量，首次同步全量拉取并下载词库文件。
 */
@RestController
@RequestMapping("/api/v1/sync")
@RequiredArgsConstructor
public class SyncController {

    private final SyncService syncService;

    /** 版本探测：数据版本（max updated_at）+ 词库文件指纹。 */
    @GetMapping("/status")
    public SyncDtos.StatusResponse status() {
        return syncService.status();
    }

    /**
     * 增量拉取：{@code since} 省略即全量。响应的 {@code serverTime} 是客户端
     * 下次增量的游标（读取前捕获，中途变更的行不会被跳过）。
     */
    @GetMapping("/pull")
    public SyncDtos.PullResponse pull(@AuthenticationPrincipal AuthUser user,
                                       @RequestParam(required = false) String since) {
        return syncService.pull(user.id(), parseInstant(since));
    }

    /**
     * 词库文件流式下发。客户端带 {@code version}（status 里的指纹）时命中即 304，
     * 避免重复下载 28MB 文件。
     */
    @GetMapping("/youdao")
    public ResponseEntity<Resource> youdao(@RequestParam(required = false) String version) {
        SyncDtos.YoudaoDbInfo info = syncService.youdaoDbInfo();
        if (!info.available()) {
            throw ApiException.notFound("DICTIONARY_UNAVAILABLE", "离线词库文件不存在");
        }
        if (version != null && !version.isBlank() && version.equals(info.version())) {
            return ResponseEntity.status(304).build();
        }
        Path path = syncService.youdaoDbPath();
        Resource resource = new FileSystemResource(path);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_LENGTH, String.valueOf(info.size()))
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(resource);
    }

    /** 推送一份离线作答：服务器重建 attempt 并复用网页判分链路。 */
    @PostMapping("/attempts")
    public SyncDtos.PushAttemptResponse pushAttempt(@AuthenticationPrincipal AuthUser user,
                                                     @RequestBody SyncDtos.PushAttemptRequest request) {
        return syncService.pushAttempt(user.id(), request);
    }

    private static Instant parseInstant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ex) {
            throw ApiException.badRequest("SYNC_BAD_SINCE", "since 时间格式不正确");
        }
    }
}
