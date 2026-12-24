package com.techenglish.review;

import com.techenglish.common.ApiException;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.concept.ConceptNodeType;
import com.techenglish.plan.PlanService;
import com.techenglish.question.Question;
import com.techenglish.question.QuestionAttemptRepository;
import com.techenglish.vocabulary.VocabularyDtos;
import com.techenglish.vocabulary.VocabularyService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DailyReviewServiceTest {

    private static final long USER_ID = 1L;

    private final ConceptNodeRepository nodeRepository = mock(ConceptNodeRepository.class);
    private final ConceptStudyStateRepository stateRepository = mock(ConceptStudyStateRepository.class);
    private final QuestionAttemptRepository attemptRepository = mock(QuestionAttemptRepository.class);
    private final VocabularyService vocabularyService = mock(VocabularyService.class);
    private final DailyReviewService service = new DailyReviewService(
            nodeRepository, stateRepository, attemptRepository, vocabularyService);

    private final LocalDate today = LocalDate.now(PlanService.APP_ZONE);

    @Test
    void firstStudySchedulesTheFirstEbbinghausReviewTomorrow() {
        when(nodeRepository.findById(7L)).thenReturn(Optional.of(node(7L, "情态动词")));
        when(stateRepository.findByUserIdAndConceptNodeId(USER_ID, 7L)).thenReturn(Optional.empty());
        when(stateRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ReviewDtos.StudyRecordResponse result = service.recordStudy(USER_ID, 7L);

        assertThat(result.lastStudiedOn()).isEqualTo(today);
        assertThat(result.nextReviewOn()).isEqualTo(today.plusDays(1));
        assertThat(result.reviewStage()).isZero();
        assertThat(result.reviewCount()).isZero();
        assertThat(result.advanced()).isTrue();
    }

    @Test
    void repeatStudyOnTheSameDayDoesNotAdvanceOrSave() {
        ConceptStudyState state = state(7L, today, 2, today.plusDays(15));
        when(nodeRepository.findById(7L)).thenReturn(Optional.of(node(7L, "情态动词")));
        when(stateRepository.findByUserIdAndConceptNodeId(USER_ID, 7L))
                .thenReturn(Optional.of(state));

        ReviewDtos.StudyRecordResponse result = service.recordStudy(USER_ID, 7L);

        assertThat(result.advanced()).isFalse();
        assertThat(result.reviewStage()).isEqualTo(2);
        assertThat(result.nextReviewOn()).isEqualTo(today.plusDays(15));
        verify(stateRepository, never()).save(any());
    }

    @Test
    void dueReviewAdvancesToTheNextEbbinghausInterval() {
        ConceptStudyState state = state(7L, today.minusDays(1), 0, today);
        when(nodeRepository.findById(7L)).thenReturn(Optional.of(node(7L, "情态动词")));
        when(stateRepository.findByUserIdAndConceptNodeId(USER_ID, 7L))
                .thenReturn(Optional.of(state));
        when(stateRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ReviewDtos.StudyRecordResponse result = service.recordStudy(USER_ID, 7L);

        assertThat(result.advanced()).isTrue();
        assertThat(result.lastStudiedOn()).isEqualTo(today);
        assertThat(result.reviewStage()).isEqualTo(1);
        assertThat(result.reviewCount()).isEqualTo(1);
        assertThat(result.nextReviewOn()).isEqualTo(today.plusDays(2));
    }

    @Test
    void earlyRevisitUpdatesLastStudiedButKeepsTheSchedule() {
        ConceptStudyState state = state(7L, today.minusDays(1), 2, today.plusDays(10));
        when(nodeRepository.findById(7L)).thenReturn(Optional.of(node(7L, "情态动词")));
        when(stateRepository.findByUserIdAndConceptNodeId(USER_ID, 7L))
                .thenReturn(Optional.of(state));
        when(stateRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ReviewDtos.StudyRecordResponse result = service.recordStudy(USER_ID, 7L);

        assertThat(result.advanced()).isFalse();
        assertThat(result.lastStudiedOn()).isEqualTo(today);
        assertThat(result.reviewStage()).isEqualTo(2);
        assertThat(result.nextReviewOn()).isEqualTo(today.plusDays(10));
    }

    @Test
    void recordStudyRejectsDirectoryNodes() {
        ConceptNode directory = new ConceptNode();
        directory.setId(8L);
        directory.setNodeType(ConceptNodeType.DIRECTORY);
        directory.setName("词法基础");
        when(nodeRepository.findById(8L)).thenReturn(Optional.of(directory));

        ApiException error = catchThrowableOfType(
                () -> service.recordStudy(USER_ID, 8L), ApiException.class);

        assertThat(error.getCode()).isEqualTo("CONCEPT_NOT_KNOWLEDGE");
    }

    @Test
    void dailyCombinesYesterdayDueAndWrongKnowledgePoints() {
        LocalDate yesterday = today.minusDays(1);
        LocalDate older = today.minusDays(4);
        List<ConceptStudyState> states = List.of(
                state(101L, yesterday, 0, today),
                state(102L, older, 2, today.minusDays(1)),
                state(103L, older, 3, today.plusDays(5)));
        when(stateRepository.findByUserId(USER_ID)).thenReturn(states);
        when(attemptRepository.conceptWrongByNode(USER_ID, Question.DOMAIN_CONCEPT))
                .thenReturn(List.<Object[]>of(
                        new Object[]{102L, "主谓一致", 2},
                        new Object[]{102L, "时态呼应", 1},
                        new Object[]{104L, "被动语态", 1},
                        new Object[]{999L, "已删除知识点", 3}));
        when(nodeRepository.findAllById(any())).thenReturn(List.of(
                node(101L, "一般现在时"),
                node(102L, "一般过去时"),
                node(104L, "被动语态")));
        when(stateRepository.countByUserIdAndLastStudiedOn(USER_ID, today)).thenReturn(2L);
        when(vocabularyService.reviewQueue(USER_ID, 6))
                .thenReturn(new VocabularyDtos.ReviewQueueResponse(2, 3, 1, List.of()));

        ReviewDtos.DailyReviewResponse result = service.daily(USER_ID);

        assertThat(result.date()).isEqualTo(today);
        assertThat(result.conceptTotal()).isEqualTo(3);
        assertThat(result.concepts())
                .extracting(ReviewDtos.ConceptReviewItem::nodeId)
                .containsExactly(101L, 102L, 104L);
        assertThat(result.concepts().get(0).reasons())
                .containsExactly(DailyReviewService.REASON_YESTERDAY,
                        DailyReviewService.REASON_EBBINGHAUS);
        assertThat(result.concepts().get(1).reasons())
                .containsExactly(DailyReviewService.REASON_EBBINGHAUS,
                        DailyReviewService.REASON_WRONG);
        assertThat(result.concepts().get(1).wrongCount()).isEqualTo(3);
        assertThat(result.concepts().get(1).wrongSubPoints())
                .containsExactly("主谓一致", "时态呼应");
        assertThat(result.concepts().get(2).reasons())
                .containsExactly(DailyReviewService.REASON_WRONG);
        assertThat(result.concepts().get(2).lastStudiedOn()).isNull();
        assertThat(result.conceptsReviewedToday()).isEqualTo(2);
        assertThat(result.vocab().dueCount()).isEqualTo(2);
        assertThat(result.vocab().upcomingCount()).isEqualTo(3);
    }

    private ConceptNode node(Long id, String name) {
        ConceptNode node = new ConceptNode();
        node.setId(id);
        node.setNodeType(ConceptNodeType.KNOWLEDGE);
        node.setName(name);
        node.setSummary(name + " 摘要");
        return node;
    }

    private ConceptStudyState state(Long nodeId, LocalDate lastStudiedOn, int stage,
                                    LocalDate nextReviewOn) {
        ConceptStudyState state = new ConceptStudyState();
        state.setUserId(USER_ID);
        state.setConceptNodeId(nodeId);
        state.setFirstStudiedOn(lastStudiedOn.minusDays(7));
        state.setLastStudiedOn(lastStudiedOn);
        state.setReviewStage(stage);
        state.setNextReviewOn(nextReviewOn);
        state.setReviewCount(stage);
        return state;
    }
}
