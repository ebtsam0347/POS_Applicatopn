package com.pos.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "document_sequences", schema = "core")
public class DocumentSequence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "doc_type", nullable = false, length = 30)
    private String docType;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(nullable = false, length = 20)
    private String prefix;

    @Column(name = "next_number", nullable = false)
    private long nextNumber;
}
