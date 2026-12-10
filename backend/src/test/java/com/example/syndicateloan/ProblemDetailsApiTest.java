package com.example.syndicateloan;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.support.Api;
import com.example.syndicateloan.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** 形の正しくない要求も、画面が分岐に使う {@code code} を持つ Problem Details で拒む。 */
@IntegrationTest
class ProblemDetailsApiTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void a_missing_field_is_rejected_with_the_field_named() {
        Api.Response response = new Api(mvc).post("/api/organizations", Map.of("name", "名前だけ")).rejected(400, "VALIDATION_FAILED");
        assertThat(response.<String>read("$.detail")).contains("kind");
    }

    @Test
    void an_unknown_enum_value_or_path_variable_is_rejected_as_malformed() {
        Api api = new Api(mvc);
        api.post("/api/organizations", Map.of("name", "x", "kind", "NOPE")).rejected(400, "MALFORMED_REQUEST");
        api.get("/api/deals/abc").rejected(400, "MALFORMED_REQUEST");
    }
}
