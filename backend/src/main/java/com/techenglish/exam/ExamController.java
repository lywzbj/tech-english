package com.techenglish.exam;

import com.techenglish.identity.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1/exams")
@RequiredArgsConstructor
public class ExamController {

    private final ExamPaperService paperService;
    private final ExamImportService importService;
    private final ExamExcelImportService excelImportService;
    private final ExamQuestionService questionService;
    private final ExamGradingService gradingService;

    /** Tag dictionary for the create/edit dropdown. */
    @GetMapping("/tags")
    public List<ExamApiDtos.TagDto> tags() {
        return paperService.tags();
    }

    @GetMapping
    public ExamApiDtos.PaperPageResponse list(@AuthenticationPrincipal AuthUser user,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "10") int size) {
        return paperService.page(user.id(), page, size);
    }

    @PostMapping
    public ExamApiDtos.PaperSummary create(@AuthenticationPrincipal AuthUser user,
                                           @Valid @RequestBody ExamApiDtos.PaperRequest request) {
        return paperService.create(user.id(), request);
    }

    @GetMapping("/{id}")
    public ExamApiDtos.PaperDetail detail(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return paperService.detail(user.id(), id);
    }

    @PutMapping("/{id}")
    public ExamApiDtos.PaperSummary update(@AuthenticationPrincipal AuthUser user,
                                           @PathVariable Long id,
                                           @Valid @RequestBody ExamApiDtos.PaperRequest request) {
        return paperService.update(user.id(), id, request);
    }

    @DeleteMapping("/{id}")
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        paperService.delete(user.id(), id);
    }

    /** Soft-deletes several papers in one transaction; ids not owned by the user are ignored. */
    @PostMapping("/batch-delete")
    public ExamApiDtos.BatchDeleteResponse batchDelete(@AuthenticationPrincipal AuthUser user,
                                                       @Valid @RequestBody ExamApiDtos.BatchDeleteRequest request) {
        return new ExamApiDtos.BatchDeleteResponse(paperService.deleteBatch(user.id(), request.ids()));
    }

    @GetMapping("/{id}/questions/{questionId}")
    public ExamApiDtos.EditableQuestion editableQuestion(@AuthenticationPrincipal AuthUser user,
                                                         @PathVariable Long id,
                                                         @PathVariable Long questionId) {
        return questionService.editable(user.id(), id, questionId);
    }

    /** Updates the saved question in place; identity, ordering and past attempts stay unchanged. */
    @PutMapping("/{id}/questions/{questionId}")
    public ExamApiDtos.PaperDetail updateQuestion(@AuthenticationPrincipal AuthUser user,
                                                  @PathVariable Long id,
                                                  @PathVariable Long questionId,
                                                  @Valid @RequestBody ExamApiDtos.QuestionUpdateRequest request) {
        return questionService.update(user.id(), id, questionId, request);
    }

    /** Removes one question from the paper (and retires the bank row). */
    @DeleteMapping("/{id}/questions/{questionId}")
    public ExamApiDtos.PaperDetail removeQuestion(@AuthenticationPrincipal AuthUser user,
                                                  @PathVariable Long id,
                                                  @PathVariable Long questionId) {
        return paperService.removeQuestion(user.id(), id, questionId);
    }

    /** Uploads a Word or Markdown file and returns an AI-extracted draft for review — persists nothing. */
    @PostMapping(value = "/{id}/import-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ExamApiDtos.ImportDraft importFile(@AuthenticationPrincipal AuthUser user,
                                              @PathVariable Long id,
                                              @RequestParam("file") MultipartFile file) {
        return importService.parseDraft(user.id(), id, file);
    }

    /** Backward-compatible alias for older clients; new clients use {@code /import-file}. */
    @PostMapping(value = "/{id}/import-docx", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ExamApiDtos.ImportDraft importDocx(@AuthenticationPrincipal AuthUser user,
                                              @PathVariable Long id,
                                              @RequestParam("file") MultipartFile file) {
        return importService.parseDraft(user.id(), id, file);
    }

    /** Downloads the backend-generated Excel question template (.xlsx). */
    @GetMapping("/import-template")
    public ResponseEntity<byte[]> importTemplate() {
        byte[] body = excelImportService.template();
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename("试卷题目导入模板.xlsx", StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(MediaType.parseMediaType(ExamExcelImportService.contentType()))
                .contentLength(body.length)
                .body(body);
    }

    /**
     * Parses an uploaded Excel workbook without AI. Header/row/cell problems
     * are returned together as a 400 with {@code errors}; an error-free upload
     * returns the draft for review.
     */
    @PostMapping(value = "/{id}/import-excel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> importExcel(@AuthenticationPrincipal AuthUser user,
                                         @PathVariable Long id,
                                         @RequestParam("file") MultipartFile file) {
        ExamExcelImportService.ParseResult result =
                excelImportService.parseDraft(user.id(), id, file);
        if (result.hasErrors()) {
            return ResponseEntity.badRequest().body(new ExamApiDtos.ExcelImportFailure(
                    "EXCEL_IMPORT_INVALID",
                    "Excel 中发现 " + result.errors().size() + " 处问题，请修正后重新上传",
                    result.errors()));
        }
        return ResponseEntity.ok(result.draft());
    }

    /** Parses Markdown typed in the browser into an editable draft — persists nothing. */
    @PostMapping("/{id}/import-markdown")
    public ExamApiDtos.ImportDraft importMarkdown(@AuthenticationPrincipal AuthUser user,
                                                  @PathVariable Long id,
                                                  @Valid @RequestBody ExamApiDtos.MarkdownImportRequest request) {
        return importService.parseMarkdownDraft(user.id(), id, request.markdown());
    }

    /** Persists the reviewed questions and links them to the paper with scores. */
    @PostMapping("/{id}/questions")
    public ExamApiDtos.SaveResponse saveQuestions(@AuthenticationPrincipal AuthUser user,
                                                  @PathVariable Long id,
                                                  @Valid @RequestBody ExamApiDtos.SaveQuestionsRequest request) {
        return questionService.saveQuestions(user.id(), id, request);
    }

    /**
     * Opens a sitting. {@code mode=PRACTICE} resumes an unfinished practice
     * attempt (no deadline, saved progress restored); {@code mode=EXAM} (or
     * omitted) starts a timed exam.
     */
    @PostMapping("/{id}/start")
    public ExamApiDtos.StartResponse start(@AuthenticationPrincipal AuthUser user,
                                           @PathVariable Long id,
                                           @RequestParam(required = false) String mode) {
        return paperService.start(user.id(), id, mode);
    }

    /** Saves practice answers and current question index for later resume. */
    @PutMapping("/attempts/{attemptId}/progress")
    public void saveProgress(@AuthenticationPrincipal AuthUser user,
                             @PathVariable Long attemptId,
                             @Valid @RequestBody ExamApiDtos.SaveProgressRequest request) {
        paperService.saveProgress(user.id(), attemptId, request);
    }

    /** Discards an unsubmitted exam attempt without keeping its snapshot or record. */
    @PostMapping("/attempts/{attemptId}/abandon")
    public void abandon(@AuthenticationPrincipal AuthUser user, @PathVariable Long attemptId) {
        paperService.abandon(user.id(), attemptId);
    }

    @PostMapping("/attempts/{attemptId}/submit")
    public ExamApiDtos.SubmitResponse submit(@AuthenticationPrincipal AuthUser user,
                                             @PathVariable Long attemptId,
                                             @Valid @RequestBody ExamApiDtos.SubmitRequest request) {
        return gradingService.submit(user.id(), attemptId, request);
    }

    /** Graded result of one historical attempt. */
    @GetMapping("/attempts/{attemptId}")
    public ExamApiDtos.SubmitResponse attemptDetail(@AuthenticationPrincipal AuthUser user,
                                                    @PathVariable Long attemptId) {
        return gradingService.attemptDetail(user.id(), attemptId);
    }
}
