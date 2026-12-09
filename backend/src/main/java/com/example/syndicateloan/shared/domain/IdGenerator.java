package com.example.syndicateloan.shared.domain;

/** 新しい行の ID を出す。アプリでは DB の順序、テストではカウンタ。 */
@FunctionalInterface
public interface IdGenerator {

    long next();
}
