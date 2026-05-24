package com.terry.duey.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.terry.duey.model.AppDate
import com.terry.duey.model.DisplayPolicy
import com.terry.duey.model.TodoItem
import com.terry.duey.ui.theme.MyTodoTheme
import com.terry.duey.viewmodel.TodoViewModel

@Composable
fun HomeworkScreen(
    viewModel: TodoViewModel,
) {
    val today = remember { AppDate.today() }
    val todos by viewModel.todos.collectAsStateWithLifecycle()
    val todayTodos by remember(todos) {
        derivedStateOf {
            todos
                .filter { it.isDisplayedOnDashboard(today) }
                .sortedWith(
                    compareBy(
                        { it.isCompleted },
                        { it.endDate },
                        { it.startDate },
                    ),
                )
        }
    }

    var selectedTodoId by remember { mutableStateOf<Long?>(null) }

    if (selectedTodoId != null) {
        val currentTodo = remember(selectedTodoId, todos) {
            todos.find { it.id == selectedTodoId }
        }
        if (currentTodo != null) {
            DetailDialog(
                todo = currentTodo,
                viewModel = viewModel,
                today = today,
                onDismiss = { selectedTodoId = null },
            )
        } else {
            selectedTodoId = null
        }
    }

    HomeworkContent(
        today = today,
        todos = todayTodos,
        onTodoClick = {
            selectedTodoId = it.id
        },
        onToggleComplete = {
            viewModel.toggleTodoCompletion(it.id)
        },
    )
}

@Composable
private fun HomeworkContent(
    today: AppDate,
    todos: List<TodoItem>,
    onTodoClick: (TodoItem) -> Unit,
    onToggleComplete: (TodoItem) -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "대시보드",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            DateSummaryCard(today = today)
            Spacer(Modifier.height(8.dp))

            Box(modifier = Modifier.fillMaxSize()) {
                if (todos.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "오늘 표시할 일정이 없습니다",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = PaddingValues(bottom = 32.dp),
                    ) {
                        item(key = "today_todos", contentType = "today_todos") {
                            TodayTodoTile(
                                today = today,
                                todos = todos,
                                onTodoClick = onTodoClick,
                                onToggleComplete = onToggleComplete,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DateSummaryCard(today: AppDate) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "오늘",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${today.month}월 ${today.day}일",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Text(
                text = "${today.dayOfWeekLabel()}요일",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun TodayTodoTile(
    today: AppDate,
    todos: List<TodoItem>,
    onTodoClick: (TodoItem) -> Unit,
    onToggleComplete: (TodoItem) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(18.dp),
            )
            .padding(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "오늘 일정",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = "${todos.count { !it.isCompleted }}",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        todos.forEachIndexed { index, todo ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }
            TodoRow(
                todo = todo,
                today = today,
                onToggleComplete = { onToggleComplete(todo) },
                onClick = { onTodoClick(todo) },
            )
        }
    }
}

@Composable
private fun TodoRow(
    todo: TodoItem,
    today: AppDate,
    onToggleComplete: () -> Unit,
    onClick: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val remainingDays = today.daysUntil(todo.endDate)
    val statusText = when {
        todo.isCompleted -> "완료"
        remainingDays < 0 -> "초과"
        remainingDays == 0 -> "오늘까지"
        else -> "D-$remainingDays"
    }
    val statusColor = when {
        todo.isCompleted -> Color(0xFF4CAF50)
        remainingDays <= 0 -> Color(0xFFE30000)
        remainingDays <= 2 -> Color(0xFFFF9500)
        else -> MaterialTheme.colorScheme.primary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = todo.isCompleted,
            onCheckedChange = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggleComplete()
            },
            modifier = Modifier.testTag("todo_checkbox_${todo.title}"),
            colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = todo.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (todo.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (todo.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                )
                Spacer(Modifier.width(6.dp))
                DisplayPolicyChip(policy = todo.displayPolicy)
            }
            if (todo.description.isNotBlank()) {
                Text(
                    text = todo.description,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (todo.isCompleted) 0.5f else 1f),
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = statusColor,
            modifier = Modifier.testTag("todo_status_${todo.title}"),
        )
    }
}

internal fun TodoItem.isDisplayedOnDashboard(today: AppDate): Boolean = when (displayPolicy) {
    DisplayPolicy.ALWAYS_UNTIL_COMPLETE -> !isCompleted
    DisplayPolicy.DATE_RANGE -> startDate <= today && today <= endDate
}

@Preview(showBackground = true)
// @Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomeworkScreenPreview() {
    val today = AppDate.today()
    val mockTodos = listOf(
        TodoItem(
            id = 1,
            title = "수학 숙제",
            description = "기하와 벡터 12p",
            startDate = today,
            endDate = today,
            categoryId = null,
        ),
        TodoItem(
            id = 2,
            title = "영어 단어",
            description = "VOCA 2000",
            startDate = today,
            endDate = today.addDays(1),
            categoryId = null,
        ),
        TodoItem(
            id = 3,
            title = "장보기",
            description = "우유, 사과",
            startDate = today.addDays(1),
            endDate = today.addDays(1),
            categoryId = null,
        ),
        TodoItem(
            id = 4,
            title = "운동하기",
            description = "조깅 5km",
            startDate = today,
            endDate = today.addDays(3),
            categoryId = null,
            isCompleted = true,
        ),
    )

    MyTodoTheme {
        HomeworkContent(
            today = today,
            todos = mockTodos.filter { it.isDisplayedOnDashboard(today) },
            onTodoClick = {},
            onToggleComplete = {},
        )
    }
}
