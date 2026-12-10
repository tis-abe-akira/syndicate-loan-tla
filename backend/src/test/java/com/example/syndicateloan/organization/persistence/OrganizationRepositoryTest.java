package com.example.syndicateloan.organization.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.syndicateloan.organization.domain.Organization;
import com.example.syndicateloan.organization.domain.OrganizationKind;
import com.example.syndicateloan.shared.domain.DomainException;
import com.example.syndicateloan.shared.domain.ErrorCode;
import com.example.syndicateloan.shared.domain.IdGenerator;
import com.example.syndicateloan.shared.domain.OrganizationId;
import com.example.syndicateloan.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 同じ組織名の登録が並んだとき、後から書く方は ORGANIZATION_NAME_TAKEN(409)で拒まれ、何も書かない。
 * 名前の確認と INSERT のあいだに、別の登録が割り込んだ場合に当たる。
 */
@IntegrationTest
class OrganizationRepositoryTest {

    @Autowired
    OrganizationRepository organizations;

    @Autowired
    IdGenerator ids;

    @Test
    void second_insert_of_the_same_name_is_rejected_as_name_taken() {
        String name = "bank-" + UUID.randomUUID();
        organizations.insert(organization(name));

        assertThatThrownBy(() -> organizations.insert(organization(name)))
                .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.error().code())
                        .isEqualTo(ErrorCode.ORGANIZATION_NAME_TAKEN));
        assertThat(organizations.findAll()).filteredOn(o -> o.name().equals(name)).hasSize(1);
    }

    private Organization organization(String name) {
        return new Organization(new OrganizationId(ids.next()), name, OrganizationKind.FINANCIAL_INSTITUTION);
    }
}
