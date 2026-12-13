package com.techenglish.dictionary;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 离线词典配置。词典库与业务主库完全分离，只读查询，不参与 JPA/事务。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.dictionary")
public class DictionaryProperties {

    /** 关闭后不再打开词典库，接口返回 503。 */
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
}
