package com.terry.duey.api;

import com.terry.duey.api.ApiResponses.DataResponse;
import com.terry.duey.auth.UserPrincipal;
import com.terry.duey.auth.UserRecord;
import com.terry.duey.auth.UserRepository;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
public class MeController {
    private final UserRepository userRepository;

    public MeController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping
    public DataResponse<MeResponse> me(@AuthenticationPrincipal UserPrincipal user) {
        UserRecord record =
                userRepository
                        .findById(user.userId())
                        .orElse(new UserRecord(user.userId(), "", "", null));
        return ApiResponses.data(new MeResponse(record.id(), record.email(), record.name()));
    }

    public record MeResponse(String id, String email, String name) {}
}
