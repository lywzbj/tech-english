package com.techenglish.seed;

import com.techenglish.wordform.WordFormBankBuilder;
import com.techenglish.wordform.WordFormItem;
import com.techenglish.wordform.WordFormItemRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Syncs the word-form bank on startup. Items are derived from the offline
 * dictionary by {@link WordFormBankBuilder} (pure dictionary source: no
 * hand-written JSON seed, no AI). The seeder stays idempotent by
 * {@code item_key}: missing items are inserted and existing text is updated,
 * while rows that disappear from the derived bank are left alone so learner
 * progress is never destroyed.
 */
@Component
@Order(12)
@RequiredArgsConstructor
public class WordFormSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(WordFormSeeder.class);

    private final WordFormItemRepository itemRepository;
    private final WordFormBankBuilder bankBuilder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<WordFormBankBuilder.Prepared> seeds = bankBuilder.build();
        if (seeds.isEmpty()) {
            log.warn("离线词库不可用或没有可派生的词形题目，跳过词形题库同步。"
                    + "可运行 python3 -I scripts/build-youdao-db.py 生成词库。");
            return;
        }
        Map<String, WordFormItem> existing = itemRepository.findByDeletedOrderByIdAsc(0).stream()
                .collect(Collectors.toMap(WordFormItem::getItemKey, Function.identity(),
                        (first, duplicate) -> first));

        List<WordFormItem> changed = new ArrayList<>();
        int added = 0;
        int updated = 0;
        int sortOrder = 0;
        for (WordFormBankBuilder.Prepared seed : seeds) {
            sortOrder += 10;
            WordFormItem item = existing.get(seed.itemKey());
            if (item == null) {
                item = new WordFormItem();
                item.setItemKey(seed.itemKey());
                added++;
            } else if (!sameContent(item, seed, sortOrder)) {
                updated++;
            } else {
                continue;
            }
            apply(item, seed, sortOrder);
            changed.add(item);
        }
        if (!changed.isEmpty()) {
            itemRepository.saveAll(changed);
        }
        log.info("Synced word-form bank: {} items ({} added, {} updated, {} unchanged)",
                seeds.size(), added, updated, seeds.size() - added - updated);
    }

    private boolean sameContent(WordFormItem item, WordFormBankBuilder.Prepared seed, int sortOrder) {
        return item.getCategory() == seed.category()
                && item.getLevel() == seed.level()
                && Objects.equals(item.getLemma(), seed.lemma())
                && Objects.equals(item.getHint(), seed.hint())
                && Objects.equals(item.getPrompt(), seed.prompt())
                && Objects.equals(item.getOptionsJson(), writeJson(seed.options()))
                && Objects.equals(item.getAnswer(), seed.answer())
                && Objects.equals(item.getAcceptedJson(), writeJson(seed.accepted()))
                && Objects.equals(item.getExplanation(), seed.explanation())
                && Objects.equals(item.getExampleEn(), seed.example())
                && item.getSortOrder() == sortOrder;
    }

    private void apply(WordFormItem item, WordFormBankBuilder.Prepared seed, int sortOrder) {
        item.setCategory(seed.category());
        item.setLevel(seed.level());
        item.setLemma(seed.lemma());
        item.setHint(seed.hint());
        item.setPrompt(seed.prompt());
        item.setOptionsJson(writeJson(seed.options()));
        item.setAnswer(seed.answer());
        item.setAcceptedJson(writeJson(seed.accepted()));
        item.setExplanation(seed.explanation());
        item.setExampleEn(seed.example());
        item.setSortOrder(sortOrder);
    }

    private String writeJson(List<String> values) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append('"').append(values.get(i).replace("\\", "\\\\")
                    .replace("\"", "\\\"")).append('"');
        }
        return json.append(']').toString();
    }
}
