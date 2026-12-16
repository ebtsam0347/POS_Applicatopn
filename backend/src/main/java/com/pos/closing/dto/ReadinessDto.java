package com.pos.closing.dto;

import java.util.List;

/** Go-live checklist. status: DONE, TODO or WARN (fine to go live, but look at it). */
public record ReadinessDto(int done, int total, List<Check> checks) {

    public record Check(String key, String title, String status, String detail, String link) {}
}
