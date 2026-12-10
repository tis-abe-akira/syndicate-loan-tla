package com.example.syndicateloan;

import com.example.syndicateloan.support.Api;
import com.example.syndicateloan.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** dev 以外のプロファイルでは、「今日」を動かす API はない。 */
@IntegrationTest
class DevClockNotExposedTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void the_clock_api_does_not_exist_outside_the_dev_profile() {
        Api api = new Api(mvc);
        api.get("/api/dev/clock").expect(404);
        api.put("/api/dev/clock", Map.of("today", "2027-01-15")).expect(404);
    }
}
