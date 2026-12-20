package com.techenglish.dictionary;

import java.util.Locale;

/**
 * 词典类型：区分英中词典与英英词典，落库到 dictionary_word.dictionary_type。
 */
public enum DictionaryType {

    /** 英中词典：英文词头，中文释义。 */
    EN_ZH,

    /** 英英词典：英文词头，英文释义。 */
    EN_EN;

    /** 根据词条方向（en2ch / en2en）推断词典类型；未知方向按英中处理。 */
    public static DictionaryType fromDirection(String direction) {
        if (direction != null) {
            String normalized = direction.trim().toLowerCase(Locale.ROOT);
            if ("en2en".equals(normalized) || "en-en".equals(normalized) || "ee".equals(normalized)) {
                return EN_EN;
            }
        }
        return EN_ZH;
    }
}
