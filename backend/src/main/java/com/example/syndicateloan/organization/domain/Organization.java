package com.example.syndicateloan.organization.domain;

import com.example.syndicateloan.shared.domain.OrganizationId;

/** 組織(organization)。参加金融機関 = 出資者 ∪ リード銀行は、どちらも FINANCIAL_INSTITUTION。 */
public record Organization(OrganizationId id, String name, OrganizationKind kind) {}
