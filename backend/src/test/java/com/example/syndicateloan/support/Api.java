package com.example.syndicateloan.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

/** API のテストから HTTP で操作する小さな道具。応答は状態コードと JSON の本文。 */
public final class Api {

    private final MockMvcTester mvc;
    private final JsonMapper json = JsonMapper.builder().build();

    public Api(MockMvcTester mvc) {
        this.mvc = mvc;
    }

    public Response get(String uri) {
        return exchange(mvc.get().uri(uri));
    }

    public Response post(String uri) {
        return exchange(mvc.post().uri(uri));
    }

    public Response post(String uri, Object body) {
        return exchange(mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    public Response put(String uri, Object body) {
        return exchange(mvc.put().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    /** 名前の重ならない組織を登録して ID を返す(テストどうしで DB を共有するため)。 */
    public long organization(String kind) {
        String name = kind + "-" + UUID.randomUUID();
        return post("/api/organizations", Map.of("name", name, "kind", kind))
                .expect(201)
                .id("$.id");
    }

    private Response exchange(MockMvcRequestBuilder request) {
        MvcTestResult result = request.exchange();
        try {
            return new Response(result.getResponse().getStatus(), result.getResponse().getContentAsString());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    public record Response(int status, String body) {

        public Response expect(int expected) {
            assertThat(status).as(body).isEqualTo(expected);
            return this;
        }

        /** 拒まれたこと: 状態コードと、Problem Details の code。 */
        public Response rejected(int expectedStatus, String expectedCode) {
            expect(expectedStatus);
            assertThat(this.<String>read("$.code")).as(body).isEqualTo(expectedCode);
            return this;
        }

        public <T> T read(String path) {
            return JsonPath.read(body, path);
        }

        public long id(String path) {
            return ((Number) read(path)).longValue();
        }
    }
}
