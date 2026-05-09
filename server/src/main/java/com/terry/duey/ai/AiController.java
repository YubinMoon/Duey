package com.terry.duey.ai;

import com.terry.duey.auth.UserPrincipal;
import com.terry.duey.sync.SyncPayload;
import com.terry.duey.sync.SyncRepository;
import java.io.IOException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/ai")
public class AiController {
    private final ScheduleAiProvider scheduleAiProvider;
    private final SyncRepository syncRepository;

    public AiController(ScheduleAiProvider scheduleAiProvider, SyncRepository syncRepository) {
        this.scheduleAiProvider = scheduleAiProvider;
        this.syncRepository = syncRepository;
    }

    @PostMapping("/schedule/voice")
    public ParsedScheduleDraft parseVoice(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam("audio") MultipartFile audio,
            @RequestParam("mimeType") String mimeType)
            throws IOException {
        SyncPayload userData = syncRepository.bootstrap(user.userId());
        return scheduleAiProvider.parseAudio(audio.getBytes(), mimeType, userData);
    }
}
