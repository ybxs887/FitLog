package com.personal.fitlog.ui.knowledge

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.ai.AiClient
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.common.SegmentedControl
import com.personal.fitlog.ui.theme.LocalFitPalette
import com.personal.fitlog.ui.train.FitnessAcademyView

/**
 * V2.14.0: standalone Fitness Knowledge Center (outside AI Coach).
 * Combines structured beginner courses (Academy) + searchable professional knowledge base (RAG source).
 */
@Composable
fun KnowledgeCenterScreen(
    state: AppState,
    app: FitApplication,
    onBack: () -> Unit,
    onAskCoach: (String) -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf("courses") }
    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("健身知识中心", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("系统课程 · 专业知识库（AI 引用来源）· 个人教程笔记", fontSize = 11.sp, color = palette.onSurfaceVariant)
            }
        }
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
            SegmentedControl(
                options = listOf("courses" to "系统课程", "knowledge" to "专业知识库", "notes" to "教程笔记"),
                selectedKey = tab, onSelect = { tab = it }
            )
        }
        val aiClient = remember { AiClient() }
        val tabStateHolder = rememberSaveableStateHolder()
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            tabStateHolder.SaveableStateProvider(tab) {
                when (tab) {
                    "courses" -> FitnessAcademyView(state = state, app = app, toast = toast)
                    "knowledge" -> KnowledgePackTab(
                        context = context,
                        toast = toast,
                        onAskCoach = { q -> onAskCoach(q) }
                    )
                    else -> TutorialNotesTab(state = state, app = app, context = context, aiClient = aiClient, toast = toast)
                }
            }
        }
    }
}
