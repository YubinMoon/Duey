package com.terry.duey.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.terry.duey.model.DisplayPolicy

@Composable
fun DisplayPolicyChip(policy: DisplayPolicy, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = displayPolicyChipLabel(policy),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

fun displayPolicyLabel(policy: DisplayPolicy): String = when (policy) {
    DisplayPolicy.DATE_RANGE -> "시작/종료 기간동안 표시"
    DisplayPolicy.ALWAYS_UNTIL_COMPLETE -> "완료 전까지 표시"
}

private fun displayPolicyChipLabel(policy: DisplayPolicy): String = when (policy) {
    DisplayPolicy.DATE_RANGE -> "기간 표시"
    DisplayPolicy.ALWAYS_UNTIL_COMPLETE -> "완료 전까지"
}
