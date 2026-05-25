package com.terry.duey.sync;

import com.terry.duey.auth.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sync/v1")
public class SyncController {
    private static final Logger log = LoggerFactory.getLogger(SyncController.class);

    private final SyncRepository syncRepository;

    public SyncController(SyncRepository syncRepository) {
        this.syncRepository = syncRepository;
    }

    @GetMapping("/changes")
    public SyncChangeSet getChanges(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam(name = "since", required = false) String since) {
        log.info("Sync getChanges start userId={} since={}", user.userId(), value(since));
        SyncChangeSet response = syncRepository.changes(user.userId(), since);
        log.info(
                "Sync getChanges success userId={} cursor={} {}",
                user.userId(),
                response.serverCursor(),
                summary(response));
        return response;
    }

    @PostMapping("/changes")
    public SyncChangeSet postChanges(
            @AuthenticationPrincipal UserPrincipal user, @RequestBody SyncChangeSet request) {
        log.info(
                "Sync postChanges start userId={} baseCursor={} {}",
                user.userId(),
                request == null ? "" : value(request.baseCursor()),
                summary(request));
        SyncChangeSet response = syncRepository.applyChanges(user.userId(), request);
        log.info(
                "Sync postChanges success userId={} cursor={} {}",
                user.userId(),
                response.serverCursor(),
                summary(response));
        return response;
    }

    @PostMapping("/full")
    public SyncChangeSet fullSync(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestBody(required = false) SyncChangeSet request) {
        log.info(
                "Sync fullSync start userId={} baseCursor={} {}",
                user.userId(),
                request == null ? "" : value(request.baseCursor()),
                summary(request));
        SyncChangeSet response = syncRepository.fullSync(user.userId(), request);
        log.info(
                "Sync fullSync success userId={} cursor={} {}",
                user.userId(),
                response.serverCursor(),
                summary(response));
        return response;
    }

    private String summary(SyncChangeSet changeSet) {
        if (changeSet == null) {
            return "categories=0 todos=0 recurringTemplates=0";
        }
        return "categories="
                + changeSet.categories().size()
                + " todos="
                + changeSet.todos().size()
                + " recurringTemplates="
                + changeSet.recurringTemplates().size();
    }

    private String value(String value) {
        return value == null ? "" : value;
    }
}
