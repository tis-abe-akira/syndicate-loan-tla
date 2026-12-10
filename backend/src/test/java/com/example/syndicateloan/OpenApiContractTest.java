package com.example.syndicateloan;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.support.Api;
import com.example.syndicateloan.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * 画面の型は OpenAPI(/v3/api-docs)から作る。応答で null になりうる項目は、OpenAPI でも null を許すと書く。
 * 書かないと、画面の型が「いつも値がある」と誤る。
 */
@IntegrationTest
class OpenApiContractTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void response_fields_that_can_be_null_are_nullable_in_the_api_docs() {
        Api.Response docs = new Api(mvc).get("/v3/api-docs").expect(200);

        Map<String, String> nullable = Map.of(
                "DealView", "facility",
                "ParticipantView", "commitmentAmount",
                "FormationApprovalView", "decidedAt",
                "FacilityLendingView", "loan",
                "DrawdownView", "executedAt",
                "ContributionView", "answeredAmount",
                "ContributionApprovalView", "decidedAt",
                "ScheduleItemView", "receivedOn");
        nullable.forEach((schema, property) -> assertThat(property(docs, schema, property))
                .as(schema + "." + property)
                .contains("null"));

        // null にならない項目は null を許さない
        assertThat(property(docs, "DealView", "id")).doesNotContain("null");
        assertThat(property(docs, "ScheduleItemView", "dueDate")).doesNotContain("null");
    }

    private static String property(Api.Response docs, String schema, String property) {
        return String.valueOf(docs.<Object>read("$.components.schemas." + schema + ".properties." + property));
    }
}
