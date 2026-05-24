# AI Schedule Voice Response Schema (App Contract)

`POST /api/ai/schedule/voice` 응답은 앱에서 저장 직전 초안 화면(NewScheduleScreen)을 채우는 계약이다.

## Required

- `title: string`

## Optional fields

- `description: string`
- `category: string`
- `startDate: string (YYYY-MM-DD)` 또는 `start_date`
- `endDate: string (YYYY-MM-DD)` 또는 `end_date`
- `displayPolicy: string` 또는 `display_policy`
- `status: string` 또는 `schedule_status`
- `priority: string`
- `completionMode: string` 또는 `completion_mode`
- `originalText: string` 또는 `original_text`
- `recurrenceRule: string` 또는 `recurrence_rule`
- `reminderRule: string` 또는 `reminder_rule`

## Enum values

### displayPolicy

- `DATE_RANGE`
- `ALWAYS_UNTIL_COMPLETE`

### status

- `ACTIVE`
- `PAUSED`
- `COMPLETED`
- `CANCELLED`
- `ARCHIVED`

### priority

- `LOW`
- `NORMAL`
- `HIGH`
- `CRITICAL`

### completionMode

- `CHECK`
- `COUNT`
- `DURATION`
- `PROGRESS`
- `AUTO`

## App fallback behavior

- `displayPolicy` 누락/파싱 실패 → `DATE_RANGE`
- `status` 누락/파싱 실패 → `ACTIVE`
- `priority` 누락/파싱 실패 → `NORMAL`
- `completionMode` 누락/파싱 실패 → `CHECK`
- `endDate < startDate`인 경우 `endDate = startDate`
