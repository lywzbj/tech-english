package com.techenglish.dictionary;

import com.techenglish.common.ApiException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Word-tag contract: names are normalised and auto-created, the whole set is
 * replaced on save (removals are soft-deleted, a soft-deleted link is revived
 * instead of re-inserted), an unknown word id is a 404, and an empty list
 * clears the word's tags.
 */
class WordTagServiceTest {

    private static final long WORD_ID = 42L;
    private static final String WORD_HEAD = "database";

    private final WordTagRepository tagRepository = mock(WordTagRepository.class);
    private final WordTagLinkRepository linkRepository = mock(WordTagLinkRepository.class);
    private final DictionaryProvider dictionaryProvider = mock(DictionaryProvider.class);

    private final WordTagService service = new WordTagService(tagRepository, linkRepository,
            dictionaryProvider);

    private DictionaryDtos.Entry entry() {
        return new DictionaryDtos.Entry(WORD_ID, WORD_HEAD, "en", "en2ch", "ˈdeɪtəbeɪs",
                "ˈdeɪtəbeɪs", List.of("ˈdeɪtəbeɪs"), List.of(), "youdao-offline");
    }

    private WordTag tag(long id, String name) {
        WordTag tag = new WordTag();
        tag.setId(id);
        tag.setName(name);
        return tag;
    }

    private WordTagLink link(long id, long tagId, int deleted) {
        WordTagLink link = new WordTagLink();
        link.setId(id);
        link.setWordId(WORD_ID);
        link.setWordHead(WORD_HEAD);
        link.setTagId(tagId);
        link.setDeleted(deleted);
        return link;
    }

    private void stubWordExists() {
        when(dictionaryProvider.findById(WORD_ID)).thenReturn(Optional.of(entry()));
    }

    private void stubSaveEcho() {
        when(tagRepository.save(any(WordTag.class))).thenAnswer(call -> {
            WordTag tag = call.getArgument(0);
            if (tag.getId() == null) {
                tag.setId(101L);
            }
            return tag;
        });
        when(linkRepository.save(any(WordTagLink.class))).thenAnswer(call -> {
            WordTagLink link = call.getArgument(0);
            if (link.getId() == null) {
                link.setId(201L);
            }
            return link;
        });
    }

    @Test
    void setCreatesMissingTagsAndLinks() {
        stubWordExists();
        when(tagRepository.findByNameAndDeleted("高频", 0)).thenReturn(Optional.empty());
        when(tagRepository.findByNameAndDeleted("数据库", 0)).thenReturn(Optional.empty());
        when(linkRepository.findByWordIdAndDeletedOrderByIdAsc(WORD_ID, 0)).thenReturn(List.of());
        when(linkRepository.findAnyByWordIdAndTagId(anyLong(), anyLong())).thenReturn(List.of());
        stubSaveEcho();

        List<DictionaryDtos.TagDto> result = service.setWordTags(WORD_ID, List.of("高频", "数据库"));

        assertThat(result).extracting(DictionaryDtos.TagDto::name)
                .containsExactly("高频", "数据库");
        // 两个标签都不存在，各建一次；两条关联也各插一行。
        verify(tagRepository, org.mockito.Mockito.times(2)).save(any(WordTag.class));
        verify(linkRepository, org.mockito.Mockito.times(2)).save(any(WordTagLink.class));
    }

    @Test
    void setReusesExistingTagAndRemovesMissingOne() {
        stubWordExists();
        WordTag kept = tag(11L, "高频");
        WordTag dropped = tag(12L, "低频");
        when(tagRepository.findByNameAndDeleted("高频", 0)).thenReturn(Optional.of(kept));
        when(linkRepository.findByWordIdAndDeletedOrderByIdAsc(WORD_ID, 0))
                .thenReturn(List.of(link(1L, kept.getId(), 0), link(2L, dropped.getId(), 0)));
        when(linkRepository.findAnyByWordIdAndTagId(WORD_ID, kept.getId()))
                .thenReturn(List.of(link(1L, kept.getId(), 0)));
        when(tagRepository.findById(dropped.getId())).thenReturn(Optional.of(dropped));
        when(tagRepository.findById(kept.getId())).thenReturn(Optional.of(kept));
        stubSaveEcho();

        List<DictionaryDtos.TagDto> result = service.setWordTags(WORD_ID, List.of("高频"));

        assertThat(result).extracting(DictionaryDtos.TagDto::name).containsExactly("高频");
        // 旧关联「低频」被软删，新关联不会重复插入。
        verify(linkRepository).delete(any(WordTagLink.class));
        verify(linkRepository, never()).save(any(WordTagLink.class));
    }

    @Test
    void setRevivesSoftDeletedLinkInsteadOfInserting() {
        stubWordExists();
        WordTag tag = tag(11L, "高频");
        when(tagRepository.findByNameAndDeleted("高频", 0)).thenReturn(Optional.of(tag));
        WordTagLink deleted = link(1L, tag.getId(), 1);
        when(linkRepository.findAnyByWordIdAndTagId(WORD_ID, tag.getId()))
                .thenReturn(List.of(deleted));
        when(linkRepository.findByWordIdAndDeletedOrderByIdAsc(WORD_ID, 0)).thenReturn(List.of());
        stubSaveEcho();

        service.setWordTags(WORD_ID, List.of("高频"));

        // 复活同一行而不是另插一行，避免 uk(tag_id, word_id, deleted) 冲突。
        verify(linkRepository).save(deleted);
        assertThat(deleted.getDeleted()).isZero();
    }

    @Test
    void emptyListClearsAllTags() {
        stubWordExists();
        WordTag tag = tag(11L, "高频");
        when(linkRepository.findByWordIdAndDeletedOrderByIdAsc(WORD_ID, 0))
                .thenReturn(List.of(link(1L, tag.getId(), 0)));
        when(tagRepository.findById(tag.getId())).thenReturn(Optional.of(tag));
        stubSaveEcho();

        List<DictionaryDtos.TagDto> result = service.setWordTags(WORD_ID, List.of());

        assertThat(result).isEmpty();
        verify(linkRepository).delete(any(WordTagLink.class));
        verify(linkRepository, never()).save(any(WordTagLink.class));
    }

    @Test
    void namesAreTrimmedDedupedAndBlankEntriesDropped() {
        stubWordExists();
        when(tagRepository.findByNameAndDeleted("高频", 0)).thenReturn(Optional.empty());
        when(linkRepository.findByWordIdAndDeletedOrderByIdAsc(WORD_ID, 0)).thenReturn(List.of());
        when(linkRepository.findAnyByWordIdAndTagId(anyLong(), anyLong())).thenReturn(List.of());
        stubSaveEcho();

        List<DictionaryDtos.TagDto> result = service.setWordTags(WORD_ID,
                java.util.Arrays.asList(" 高频 ", null, "", "高频"));

        assertThat(result).extracting(DictionaryDtos.TagDto::name).containsExactly("高频");
        verify(tagRepository).save(any(WordTag.class));
    }

    @Test
    void tooManyTagsIsRejected() {
        stubWordExists();

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.setWordTags(WORD_ID, java.util.stream.IntStream.rangeClosed(1, 21)
                        .mapToObj(i -> "标签" + i).toList()));

        assertThat(error.getCode()).isEqualTo("TOO_MANY_TAGS");
    }

    @Test
    void unknownWordIsNotFound() {
        when(dictionaryProvider.findById(WORD_ID)).thenReturn(Optional.empty());

        ApiException error = catchThrowableOfType(ApiException.class,
                () -> service.setWordTags(WORD_ID, List.of("高频")));

        assertThat(error.getCode()).isEqualTo("WORD_NOT_FOUND");
        verify(linkRepository, never()).save(any(WordTagLink.class));
    }

    @Test
    void wordHintAllowsOnlineOnlySyntheticId() {
        long onlineId = -123456L;
        when(tagRepository.findByNameAndDeleted("高频", 0)).thenReturn(Optional.empty());
        when(linkRepository.findByWordIdAndDeletedOrderByIdAsc(onlineId, 0)).thenReturn(List.of());
        when(linkRepository.findAnyByWordIdAndTagId(eq(onlineId), anyLong())).thenReturn(List.of());
        stubSaveEcho();

        service.setWordTags(onlineId, List.of("高频"), "  serendipity ");

        verify(dictionaryProvider, never()).findById(anyLong());
        org.mockito.ArgumentCaptor<WordTagLink> captor =
                org.mockito.ArgumentCaptor.forClass(WordTagLink.class);
        verify(linkRepository).save(captor.capture());
        assertThat(captor.getValue().getWordId()).isEqualTo(onlineId);
        assertThat(captor.getValue().getWordHead()).isEqualTo("serendipity");
    }

    @Test
    void wordTagsJoinsLiveTagNames() {
        WordTag tag = tag(11L, "高频");
        WordTag orphan = tag(12L, "孤儿");
        orphan.setDeleted(1);
        when(linkRepository.findByWordIdAndDeletedOrderByIdAsc(WORD_ID, 0))
                .thenReturn(List.of(link(1L, tag.getId(), 0), link(2L, orphan.getId(), 0)));
        when(tagRepository.findById(tag.getId())).thenReturn(Optional.of(tag));
        when(tagRepository.findById(orphan.getId())).thenReturn(Optional.of(orphan));

        List<DictionaryDtos.TagDto> result = service.wordTags(WORD_ID);

        // 软删标签的孤儿关联直接跳过。
        assertThat(result).extracting(DictionaryDtos.TagDto::name).containsExactly("高频");
    }

    @Test
    void listTagsCountsLiveLinks() {
        when(tagRepository.findByDeletedOrderByIdAsc(0))
                .thenReturn(List.of(tag(11L, "高频")));
        when(linkRepository.countByTagIdAndDeleted(11L, 0)).thenReturn(3L);

        List<DictionaryDtos.TagDto> result = service.listTags();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).wordCount()).isEqualTo(3L);
    }
}
