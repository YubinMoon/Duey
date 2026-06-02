package com.terry.duey.api;

import java.util.List;

public final class ApiResponses {
    private ApiResponses() {}

    public static <T> DataResponse<T> data(T data) {
        return new DataResponse<>(data);
    }

    public static <T> ListResponse<T> list(List<T> data, PageMeta meta) {
        return new ListResponse<>(data, meta);
    }

    public record DataResponse<T>(T data) {}

    public record ListResponse<T>(List<T> data, PageMeta meta) {}

    public record PageMeta(int page, int size, long total) {}
}
