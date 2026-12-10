package com.example.syndicateloan.organization.web;

import com.example.syndicateloan.organization.application.OrganizationService;
import com.example.syndicateloan.organization.domain.Organization;
import com.example.syndicateloan.organization.domain.OrganizationKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/organizations")
public class OrganizationController {

    public record RegisterOrganizationRequest(
            @NotBlank @Size(max = 200) String name, @NotNull OrganizationKind kind) {}

    public record OrganizationView(long id, String name, OrganizationKind kind) {

        static OrganizationView of(Organization o) {
            return new OrganizationView(o.id().value(), o.name(), o.kind());
        }
    }

    private final OrganizationService organizations;

    public OrganizationController(OrganizationService organizations) {
        this.organizations = organizations;
    }

    @PostMapping
    public ResponseEntity<OrganizationView> register(@Valid @RequestBody RegisterOrganizationRequest request) {
        Organization organization = organizations.register(request.name(), request.kind());
        return ResponseEntity.created(URI.create("/api/organizations/" + organization.id()))
                .body(OrganizationView.of(organization));
    }

    @GetMapping
    public List<OrganizationView> list() {
        return organizations.list().stream().map(OrganizationView::of).toList();
    }
}
