package com.skullcreak.darby.ui.board

import com.skullcreak.darby.data.model.TaskDto
import com.skullcreak.darby.data.model.TaskStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskBoardGroupingTest {

    private fun task(
        id: String,
        status: String,
        parentTaskId: String? = null,
        updatedAt: String? = null
    ) = TaskDto(
        id = id,
        teamId = "team-1",
        title = "Task $id",
        status = status,
        parentTaskId = parentTaskId,
        updatedAt = updatedAt
    )

    @Test
    fun groupsTasksAcrossAllFourCanonicalStagesWithoutOtherTab() {
        val tasks = listOf(
            task("1", "To Do", updatedAt = "2026-12-16T10:00:00Z"),
            task("2", "In Progress", updatedAt = "2026-12-16T11:00:00Z"),
            task("3", "Waiting for Review", updatedAt = "2026-12-16T12:00:00Z"),
            task("4", "Completed", updatedAt = "2026-12-16T13:00:00Z"),
            task("5", "to do", updatedAt = "2026-12-16T14:00:00Z")
        )

        val grouped = TaskBoardGrouper.groupTasks(tasks)

        assertEquals(TaskStage.canonicalStages, grouped.stages)
        assertFalse(TaskStage.OTHER in grouped.stages)
        assertEquals(2, grouped.tasksByStage[TaskStage.TO_DO]?.size)
        // Sorted newest-updated first
        assertEquals("5", grouped.tasksByStage[TaskStage.TO_DO]?.first()?.id)
        assertEquals(1, grouped.tasksByStage[TaskStage.IN_PROGRESS]?.size)
        assertEquals(1, grouped.tasksByStage[TaskStage.WAITING_FOR_REVIEW]?.size)
        assertEquals(1, grouped.tasksByStage[TaskStage.COMPLETED]?.size)
    }

    @Test
    fun unexpectedStatusSurfacesInOtherBucketAndCountsSubtasks() {
        val tasks = listOf(
            task("parent-1", "In Progress"),
            task("child-1", "To Do", parentTaskId = "parent-1"),
            task("child-2", "Completed", parentTaskId = "parent-1"),
            task("weird-1", "Blocked On External")
        )

        val grouped = TaskBoardGrouper.groupTasks(tasks)

        assertTrue(TaskStage.OTHER in grouped.stages)
        assertEquals(1, grouped.tasksByStage[TaskStage.OTHER]?.size)
        assertEquals("weird-1", grouped.tasksByStage[TaskStage.OTHER]?.first()?.id)
        assertEquals(2, grouped.subtaskCountByTaskId["parent-1"])
        assertEquals(2, grouped.subtasksByParentId["parent-1"]?.size)
        assertEquals(null, grouped.subtaskCountByTaskId["child-1"])
    }
}
