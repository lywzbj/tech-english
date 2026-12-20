package com.techenglish.dictionary;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 词典配置：在线有道词典优先，离线词库兜底。离线词库与业务主库完全分离，
 * 只读查询，不参与 JPA/事务。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.dictionary")
public class DictionaryProperties {

    /** 关闭后不再打开离线词典库。 */
    private boolean enabled = true;

    /** 相对启动目录（backend/）；默认即 scripts/build-youdao-db.py 的输出位置。 */
    private String path = "./data/youdao.db";

    /** 只读查询连接池上限。SQLite 支持多读并发，本地文件场景 4 已足够。 */
    private int poolSize = 4;

    /** 未显式传 limit 时的联想词条数。 */
    private int suggestDefaultLimit = 10;

    /** 单次联想最多返回的词条数，防止调用方一次拉走太多数据。 */
    private int suggestMaxLimit = 20;

    /** 联想列表里首条释义的截断长度。 */
    private int briefLength = 72;

    /** 有道在线词典（dict.youdao.com/jsonapi）配置。 */
    private Online online = new Online();

    @Getter
    @Setter
    public static class Online {

        /** 关闭后查词只走离线词库。 */
        private boolean enabled = true;

        /** jsonapi 地址；默认查询参数 q=<word>&le=eng。 */
        private String baseUrl = "https://dict.youdao.com/jsonapi";

        /** 建立连接超时；断网场景下应尽快切到离线兜底。 */
        private int connectTimeoutMs = 1500;

        /** 单次请求读取超时。 */
        private int readTimeoutMs = 2500;

        /** 成功响应的内存缓存时间（分钟）；<=0 表示不缓存。 */
        private int cacheMinutes = 30;

        /** 内存缓存最多保留的词条数。 */
        private int cacheMaxSize = 2000;

        /** 网络失败后暂停在线查询、直接走离线的冷却时间（秒）。 */
        private int failureCooldownSeconds = 30;
    }
}
