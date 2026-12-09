package com.example.syndicateloan.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.syndicateloan.shared.domain.ErrorCode;
import com.example.syndicateloan.shared.domain.Result;

/** 集約の操作が、期待したエラーコードで拒まれたこと。 */
public final class Rejection {

    private Rejection() {}

    public static void assertRejected(Result<?> result, ErrorCode expected) {
        assertThat(result).isInstanceOf(Result.Err.class);
        assertThat(((Result.Err<?>) result).error().code()).isEqualTo(expected);
    }
}
