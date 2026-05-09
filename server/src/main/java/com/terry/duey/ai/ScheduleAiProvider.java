package com.terry.duey.ai;

import com.terry.duey.sync.SyncPayload;

public interface ScheduleAiProvider {
    ParsedScheduleDraft parseAudio(byte[] audioBytes, String mimeType, SyncPayload userData);
}
