package com.example.syndicateloan.shared.domain;

/** 集約の操作の結果。新しい集約か、拒んだ理由のどちらか。 */
public sealed interface Result<T> permits Result.Ok, Result.Err {

    record Ok<T>(T value) implements Result<T> {}

    record Err<T>(DomainError error) implements Result<T> {}

    static <T> Result<T> ok(T value) {
        return new Ok<>(value);
    }

    static <T> Result<T> err(ErrorCode code, String detail) {
        return new Err<>(new DomainError(code, detail));
    }

    default T orElseThrow() {
        return switch (this) {
            case Ok<T> ok -> ok.value();
            case Err<T> err -> throw new DomainException(err.error());
        };
    }
}
