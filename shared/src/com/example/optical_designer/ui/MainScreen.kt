package com.example.optical_designer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.optical_designer.engine.AnalyticalOpticsEngine
import com.example.optical_designer.model.LightSource
import com.example.optical_designer.model.OpticalElement
import com.example.optical_designer.storage.ProjectRepository
import kotlinx.coroutines.launch

enum class NavTab(val title: String) {
    VIEWER("Viewer"),
    ELEMENTS("Elements"),
    ANALYSIS("Analysis")
}

@Composable
fun OpticalDesignerApp() {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    // Load active project session from persistent storage
    var currentProject by remember { mutableStateOf(ProjectRepository.loadActiveProject()) }
    var lightSource by remember(currentProject.id) { mutableStateOf(currentProject.source) }
    var opticalElements by remember(currentProject.id) { mutableStateOf(currentProject.elements) }

    var showProjectManager by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Auto-persist active project session whenever lightSource, opticalElements, or project name changes
    fun persistActiveSession(
        updatedSource: LightSource = lightSource,
        updatedElements: List<OpticalElement> = opticalElements,
        updatedName: String = currentProject.name
    ) {
        val updatedProject = currentProject.copy(
            name = updatedName,
            source = updatedSource,
            elements = updatedElements
        )
        currentProject = updatedProject
        ProjectRepository.saveActiveProject(updatedProject)
    }

    // Compute live analytical optics result
    val opticsResult = remember(lightSource, opticalElements) {
        AnalyticalOpticsEngine.calculateSystem(lightSource, opticalElements)
    }

    BoxWithConstraints {
        val isLandscape = maxWidth > maxHeight

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .height(36.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = currentProject.name,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { showProjectManager = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(26.dp)
                        ) {
                            Text("📁 Projects", fontSize = 11.sp)
                        }
                    }
                }
            },
            bottomBar = {
                if (isLandscape) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowElevation = 4.dp,
                        modifier = Modifier.height(40.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NavTab.entries.forEachIndexed { index, tab ->
                                val isSelected = selectedTab == index
                                val containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                                val contentColor = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

                                Surface(
                                    selected = isSelected,
                                    onClick = { selectedTab = index },
                                    shape = RoundedCornerShape(16.dp),
                                    color = containerColor,
                                    contentColor = contentColor,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .padding(horizontal = 4.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = when (tab) {
                                                NavTab.VIEWER -> "🔍"
                                                NavTab.ELEMENTS -> "⚙️"
                                                NavTab.ANALYSIS -> "📊"
                                            },
                                            fontSize = 13.sp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = tab.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    NavigationBar {
                        NavTab.entries.forEachIndexed { index, tab ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                label = { Text(tab.title) },
                                icon = {
                                    Text(
                                        text = when (tab) {
                                            NavTab.VIEWER -> "🔍"
                                            NavTab.ELEMENTS -> "⚙️"
                                            NavTab.ANALYSIS -> "📊"
                                        },
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (NavTab.entries[selectedTab]) {
                    NavTab.VIEWER -> {
                        RayTraceView(
                            source = lightSource,
                            elements = opticalElements,
                            opticsResult = opticsResult,
                            onElementsChange = { newElements ->
                                opticalElements = newElements
                                persistActiveSession(updatedElements = newElements)
                            }
                        )
                    }
                    NavTab.ELEMENTS -> {
                        ElementsEditorView(
                            source = lightSource,
                            onSourceChange = { newSource ->
                                lightSource = newSource
                                persistActiveSession(updatedSource = newSource)
                            },
                            elements = opticalElements,
                            onElementsChange = { newElements ->
                                opticalElements = newElements
                                persistActiveSession(updatedElements = newElements)
                            },
                            onSelectPreset = { preset ->
                                lightSource = preset.source
                                opticalElements = preset.elements
                                persistActiveSession(
                                    updatedSource = preset.source,
                                    updatedElements = preset.elements,
                                    updatedName = preset.name
                                )
                            }
                        )
                    }
                    NavTab.ANALYSIS -> {
                        AnalysisView(
                            source = lightSource,
                            elements = opticalElements,
                            result = opticsResult
                        )
                    }
                }
            }
        }
    }

    if (showProjectManager) {
        ProjectManagerDialog(
            currentProject = currentProject,
            onProjectNameChange = { newName ->
                persistActiveSession(updatedName = newName)
            },
            onSaveProject = {
                val saved = ProjectRepository.saveProjectToLibrary(currentProject)
                currentProject = saved
                scope.launch {
                    snackbarHostState.showSnackbar("Project '${saved.name}' saved!")
                }
            },
            onLoadProject = { loaded ->
                currentProject = loaded
                lightSource = loaded.source
                opticalElements = loaded.elements
                ProjectRepository.saveActiveProject(loaded)
                scope.launch {
                    snackbarHostState.showSnackbar("Loaded project '${loaded.name}'")
                }
            },
            onLoadPreset = { preset ->
                val newProject = ProjectRepository.createNewProject(name = preset.name, preset = preset)
                currentProject = newProject
                lightSource = newProject.source
                opticalElements = newProject.elements
                scope.launch {
                    snackbarHostState.showSnackbar("Loaded preset '${preset.name}'")
                }
            },
            onNewProject = {
                val newProject = ProjectRepository.createNewProject("New Optical Design")
                currentProject = newProject
                lightSource = newProject.source
                opticalElements = newProject.elements
                scope.launch {
                    snackbarHostState.showSnackbar("Created new project")
                }
            },
            onDismissRequest = { showProjectManager = false }
        )
    }
}
