package com.terry.duey.api;

public final class PageSupport {
    public static final int DEFAULT_SIZE = 50;
    public static final int MAX_SIZE = 100;

    private PageSupport() {}

    public static int page(int page) {
        return Math.max(0, page);
    }

    public static int size(int size) {
        if (size <= 0) {
            return DEFAULT_SIZE;
        }
        return Math.min(size, MAX_SIZE);
    }

    public static int offset(int page, int size) {
        return page(page) * size(size);
    }
}
