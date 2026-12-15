package com.techenglish.exam;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import com.techenglish.concept.ConceptNode;
import com.techenglish.concept.ConceptNodeRepository;
import com.techenglish.concept.ConceptNodeType;
import com.techenglish.question.QuestionRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExamPaperServiceTest {

    private static final long USER_ID = 1L;
    private static final long PAPER_ID = 10L;
    private static final long CONCEPT_ID = 7L;

    private final ExamPaperRepository paperRepository = mock(ExamPaperRepository.class);
    private final ExamPaperQuestionRepository linkRepository = mock(ExamPaperQuestionRepository.class);
    private final ExamAttemptRepository attemptRepository = mock(ExamAttemptRepository.class);
    private final QuestionRepository questionRepository = mock(QuestionRepository.class);
    private final ExamAttemptSnapshotService snapshotService = mock(ExamAttemptSnapshotService.class);
    private final ConceptNodeRepository conceptNodeRepository = mock(ConceptNodeRepository.class);
    private final ExamPaperService service = new ExamPaperService(
            paperRepository, linkRepository, attemptRepository, questionRepository,
            snapshotService, conceptNodeRepository, new ObjectMapper());

    @Test
    void createStoresTheSelectedKnowledgeNodeAndReturnsItsName() {
        when(conceptNodeRepository.findById(CONCEPT_ID)).thenReturn(Optional.of(concept()));
        when(paperRepository.save(any(ExamPaper.class))).thenAnswer(inv -> inv.getArgument(0));

        ExamApiDtos.PaperSummary summary = service.create(USER_ID, request(CONCEPT_ID));

        assertThat(summary.conceptNodeId()).isEqualTo(CONCEPT_ID);
        assertThat(summary.conceptName()).isEqualTo("一般现在时");
    }

    @Test
    void directoryNodesCannotBeLinkedAsASource() {
        ConceptNode directory = concept();
        directory.setNodeType(ConceptNodeType.DIRECTORY);
        when(conceptNodeRepository.findById(CONCEPT_ID)).thenReturn(Optional.of(directory));

        ApiException ex = catchThrowableOfType(
                () -> service.create(USER_ID, request(CONCEPT_ID)), ApiException.class);

        assertThat(ex.getCode()).isEqualTo("EXAM_CONCEPT_NOT_KNOWLEDGE");
        verify(paperRepository, never()).save(any());
    }

    @Test
    void updateCanClearTheConceptAssociation() {
        ExamPaper paper = paper();
        paper.setConceptNodeId(CONCEPT_ID);
        when(paperRepository.findByIdAndUserIdAndDeleted(PAPER_ID, USER_ID, 0))
                .thenReturn(Optional.of(paper));
        when(linkRepository.countByExamPaperIdAndDeleted(PAPER_ID, 0)).thenReturn(0L);
        when(attemptRepository
                .findByExamPaperIdAndUserIdAndDeletedOrderByStartedAtDesc(PAPER_ID, USER_ID, 0))
                .thenReturn(List.of());

        ExamApiDtos.PaperSummary summary = service.update(USER_ID, PAPER_ID, request(null));

        assertThat(paper.getConceptNodeId()).isNull();
        assertThat(summary.conceptNodeId()).isNull();
        assertThat(summary.conceptName()).isNull();
    }

    @Test
    void listResolvesConceptNamesForTheDisplayColumn() {
        ExamPaper paper = paper();
        paper.setConceptNodeId(CONCEPT_ID);
        when(paperRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0))
                .thenReturn(List.of(paper));
        when(linkRepository.findByExamPaperIdInAndDeleted(anyCollection(), any()))
                .thenReturn(List.of());
        when(attemptRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0))
                .thenReturn(List.of());
        when(conceptNodeRepository.findAllById(anyIterable())).thenReturn(List.of(concept()));

        List<ExamApiDtos.PaperSummary> list = service.list(USER_ID);

        assertThat(list).singleElement().satisfies(summary -> {
            assertThat(summary.conceptNodeId()).isEqualTo(CONCEPT_ID);
            assertThat(summary.conceptName()).isEqualTo("一般现在时");
        });
    }

    @Test
    void listHandlesPapersWithoutAConceptAssociation() {
        ExamPaper paper = paper();
        when(paperRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0))
                .thenReturn(List.of(paper));
        when(linkRepository.findByExamPaperIdInAndDeleted(anyCollection(), any()))
                .thenReturn(List.of());
        when(attemptRepository.findByUserIdAndDeletedOrderByIdDesc(USER_ID, 0))
                .thenReturn(List.of());

        List<ExamApiDtos.PaperSummary> list = service.list(USER_ID);

        assertThat(list).singleElement().satisfies(summary -> {
            assertThat(summary.conceptNodeId()).isNull();
            assertThat(summary.conceptName()).isNull();
        });
        verify(conceptNodeRepository, never()).findAllById(anyIterable());
    }

    private ExamApiDtos.PaperRequest request(Long conceptNodeId) {
        return new ExamApiDtos.PaperRequest("Unit 5", "UNIT", 60, conceptNodeId);
    }

    private ExamPaper paper() {
        ExamPaper paper = new ExamPaper();
        paper.setId(PAPER_ID);
        paper.setUserId(USER_ID);
        paper.setName("Unit 5");
        paper.setTag("UNIT");
        paper.setDurationMinutes(60);
        paper.setTotalScore(BigDecimal.ZERO);
        paper.setCreatedAt(Instant.now());
        paper.setUpdatedAt(Instant.now());
        return paper;
    }

    private ConceptNode concept() {
        ConceptNode node = new ConceptNode();
        node.setId(CONCEPT_ID);
        node.setNodeType(ConceptNodeType.KNOWLEDGE);
        node.setName("一般现在时");
        node.setPath("/1/");
        node.setDepth(1);
        return node;
    }
}
