package com.terry.duey.sync;

import java.util.List;

public record SyncChangeSet(
        String serverCursor,
        String baseCursor,
        List<SyncPayload.CategoryPayload> categories,
        List<SyncPayload.TodoPayload> todos,
        List<SyncPayload.RecurringTemplatePayload> recurringTemplates) {
    public SyncChangeSet {
        categories = categories == null ? List.of() : categories;
        todos = todos == null ? List.of() : todos;
        recurringTemplates = recurringTemplates == null ? List.of() : recurringTemplates;
    }
}
