package com.techenglish.wordform;

import com.techenglish.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLRestriction;

import java.time.Instant;

/**
 * One item selected for a session, including the learner's answer. Rows make
 * sessions resumable after a page refresh and let finish rebuild the review.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "word_form_session_item")
@SQLRestriction("deleted = 0")
public class WordFormSessionItem extends BaseEntity {

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(nullable = false)
    private int position;

    @Column(length = 120)
    private String answer;

    @Column
    private Boolean correct;

    @Column(name = "answered_at")
    private Instant answeredAt;
}
