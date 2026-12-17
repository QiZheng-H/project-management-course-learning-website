package com.spm.common.api;

import java.util.List;

/**
 * 统一分页结构：records、total、page、size。page 从 1 开始。
 */
public record PageResponse<T>(List<T> records, long total, long page, long size) {

    public PageResponse {
        records = List.copyOf(records);
    }
}
