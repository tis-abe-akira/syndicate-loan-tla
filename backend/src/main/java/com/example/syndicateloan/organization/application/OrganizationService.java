package com.example.syndicateloan.organization.application;

import static com.example.syndicateloan.shared.domain.ErrorCode.ORGANIZATION_KIND_MISMATCH;
import static com.example.syndicateloan.shared.domain.ErrorCode.ORGANIZATION_NAME_TAKEN;
import static com.example.syndicateloan.shared.domain.ErrorCode.ORGANIZATION_NOT_FOUND;

import com.example.syndicateloan.organization.domain.Organization;
import com.example.syndicateloan.organization.domain.OrganizationKind;
import com.example.syndicateloan.organization.persistence.OrganizationRepository;
import com.example.syndicateloan.shared.domain.DomainException;
import com.example.syndicateloan.shared.domain.IdGenerator;
import com.example.syndicateloan.shared.domain.OrganizationId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrganizationService {

    private final OrganizationRepository organizations;
    private final IdGenerator ids;

    public OrganizationService(OrganizationRepository organizations, IdGenerator ids) {
        this.organizations = organizations;
        this.ids = ids;
    }

    @Transactional
    public Organization register(String name, OrganizationKind kind) {
        if (organizations.existsByName(name)) {
            throw new DomainException(ORGANIZATION_NAME_TAKEN, "組織名 " + name + " はすでに登録されている");
        }
        Organization organization = new Organization(new OrganizationId(ids.next()), name, kind);
        organizations.insert(organization);
        return organization;
    }

    @Transactional(readOnly = true)
    public List<Organization> list() {
        return organizations.findAll();
    }

    /** 操作の相手の組織が、あって、期待した種類であること(融資案件の借り手・リード銀行・出資者)。 */
    @Transactional(readOnly = true)
    public Organization require(OrganizationId id, OrganizationKind kind) {
        Organization organization = organizations
                .find(id)
                .orElseThrow(() -> new DomainException(ORGANIZATION_NOT_FOUND, "組織 " + id + " がない"));
        if (organization.kind() != kind) {
            throw new DomainException(
                    ORGANIZATION_KIND_MISMATCH, "組織 " + id + " は " + kind + " ではない(" + organization.kind() + ")");
        }
        return organization;
    }

    @Transactional(readOnly = true)
    public Map<Long, String> names(Collection<Long> ids) {
        return organizations.names(ids);
    }
}
