package com.example.syndicateloan.shared.domain;

/** {@link Result.Err} をアプリケーションの層で例外にしたもの。Web の層が RFC 9457 の Problem Details にする。 */
public class DomainException extends RuntimeException {

    private final DomainError error;

    public DomainException(DomainError error) {
        super(error.code() + ": " + error.detail());
        this.error = error;
    }

    public DomainException(ErrorCode code, String detail) {
        this(new DomainError(code, detail));
    }

    public DomainError error() {
        return error;
    }
}
