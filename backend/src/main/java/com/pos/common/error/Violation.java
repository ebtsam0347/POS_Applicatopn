package com.pos.common.error;

/** One invalid field in a request, shown next to that field in the form. */
public record Violation(String field, String code, String message) {}
