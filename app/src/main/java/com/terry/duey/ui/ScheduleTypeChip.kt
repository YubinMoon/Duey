package com.terry.duey.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.terry.duey.model.ScheduleType

@Composable
fun ScheduleTypeChip(type: ScheduleType, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = typeLabel(type),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

fun typeLabel(type: ScheduleType): String = when (type) {
    ScheduleType.EVENT -> "이벤트"
    ScheduleType.DEADLINE -> "마감"
    ScheduleType.ROUTINE -> "루틴"
    ScheduleType.CONDITIONAL_ROUTINE -> "조건부"
    ScheduleType.PERIODIC_TASK -> "기간 작업"
    ScheduleType.PROJECT_TASK -> "프로젝트"
    ScheduleType.REMINDER -> "리마인더"
    ScheduleType.MAINTENANCE -> "유지보수"
    ScheduleType.OPEN_ENDED_TASK -> "상시 오늘할일"
}
