package com.example.syndicateloan.shared.web;

import com.example.syndicateloan.shared.domain.DomainError;
import com.example.syndicateloan.shared.domain.DomainException;
import java.net.URI;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * 拒んだ操作を RFC 9457 の Problem Details にする。{@code code} は呼び出し側(画面)が分岐に使うコード、
 * {@code detail} は人が読む説明。状態コードは、見つからない 404、今の状態ではできない 409、業務ルールに合わない 422、
 * 要求の形が正しくない 400。
 *
 * <p>Spring Boot の Problem Details の既定の処理(spring.mvc.problemdetails)より先に動かす。後だと、400 の例外を
 * 既定の処理が先に受け、{@code code} のない本文を返すため。ここで扱わない例外は既定の処理に任せる。
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiExceptionHandler {

    @ExceptionHandler(DomainException.class)
    ProblemDetail domain(DomainException e) {
        DomainError error = e.error();
        HttpStatus status =
                switch (error.code().kind()) {
                    case NOT_FOUND -> HttpStatus.NOT_FOUND;
                    case CONFLICT -> HttpStatus.CONFLICT;
                    case INVALID -> HttpStatus.UNPROCESSABLE_CONTENT;
                };
        return problem(status, error.code().name(), error.detail());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalid(MethodArgumentNotValidException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .collect(Collectors.joining(", "));
        return problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", detail);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ProblemDetail unreadable(Exception e) {
        return problem(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", "要求の形が正しくない");
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("urn:syndicate-loan:problem:" + code.toLowerCase(Locale.ROOT).replace('_', '-')));
        problem.setTitle(code);
        problem.setProperty("code", code);
        return problem;
    }
}
