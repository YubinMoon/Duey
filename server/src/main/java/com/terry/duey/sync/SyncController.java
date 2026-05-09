package com.terry.duey.sync;

import com.terry.duey.auth.UserPrincipal;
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
    private final SyncRepository syncRepository;

    public SyncController(SyncRepository syncRepository) {
        this.syncRepository = syncRepository;
    }

    @GetMapping("/changes")
    public SyncChangeSet getChanges(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam(name = "since", required = false) String since) {
        return syncRepository.changes(user.userId(), since);
    }

    @PostMapping("/changes")
    public SyncChangeSet postChanges(
            @AuthenticationPrincipal UserPrincipal user, @RequestBody SyncChangeSet request) {
        return syncRepository.applyChanges(user.userId(), request);
    }

    @PostMapping("/full")
    public SyncChangeSet fullSync(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestBody(required = false) SyncChangeSet request) {
        return syncRepository.fullSync(user.userId(), request);
    }
}
