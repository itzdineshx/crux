package com.openfield.app.feature.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openfield.app.core.components.InlineMarkdown
import com.openfield.app.core.components.MarkdownContent
import com.openfield.app.core.components.MermaidDiagramCard
import com.openfield.app.core.components.SvgDiagramCard
import com.openfield.app.core.components.TypingIndicator
import com.openfield.app.core.text.Markdown
import com.openfield.app.core.theme.CardShape
import com.openfield.app.core.theme.OpenFieldAmber
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldCardBorder
import com.openfield.app.core.theme.OpenFieldDivider
import com.openfield.app.core.theme.OpenFieldEmerald
import com.openfield.app.core.theme.OpenFieldError
import com.openfield.app.core.theme.OpenFieldErrorBg
import com.openfield.app.core.theme.OpenFieldIndigo
import com.openfield.app.core.theme.LocalCruxPalette
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldPrimaryBlueBorder
import com.openfield.app.core.theme.OpenFieldPrimaryBlueLight
import com.openfield.app.core.theme.OpenFieldPurple
import com.openfield.app.core.theme.OpenFieldSecondaryBackground
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.core.theme.OpenFieldTeal
import com.openfield.app.core.theme.OpenFieldWarning
import com.openfield.app.core.theme.OpenFieldWarningBg
import com.openfield.app.feature.ai.controller.TutorNote
import com.openfield.app.feature.ai.controller.TutorNoteKind
import com.openfield.app.feature.ai.controller.TutorNoteStatus
import com.openfield.app.feature.ai.mode.DiagramSegment
import com.openfield.app.feature.ai.mode.DynamicLessonSection
import com.openfield.app.feature.ai.mode.LessonAlgorithmTrace
import com.openfield.app.feature.ai.mode.LessonCodeExample
import com.openfield.app.feature.ai.mode.LessonCompareRow
import com.openfield.app.feature.ai.mode.LessonDiagram
import com.openfield.app.feature.ai.mode.LessonEquation
import com.openfield.app.feature.ai.mode.LessonPart
import com.openfield.app.feature.ai.mode.LessonSection
import com.openfield.app.feature.ai.mode.LessonTerm
import com.openfield.app.feature.ai.mode.LessonTimelineEvent
import com.openfield.app.feature.ai.mode.LessonWorkflowStep
import com.openfield.app.feature.ai.mode.StructuredLesson

// Generative-UI blocks for Learn & Explain. Every block renders model output only; a block is
// shown only when the model actually produced that kind of content for the topic.

private val partAccents = listOf(OpenFieldPrimaryBlue, OpenFieldTeal, OpenFieldPurple, OpenFieldAmber, OpenFieldIndigo, OpenFieldEmerald)

@Composable
fun LessonBlockCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    container: Color = OpenFieldBackground,
    borderColor: Color = OpenFieldCardBorder,
    accent: Color = OpenFieldPrimaryBlue,
    content: @Composable () -> Unit
) {
    Surface(
        shape = CardShape,
        color = container,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { heading() }) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp, color = OpenFieldNavyText)
                )
            }
            content()
        }
    }
}

private fun parseDiagramColor(name: String, index: Int, isDark: Boolean = false): Color {
    val clean = name.lowercase().trim()
    if (isDark) {
        return when {
            clean.contains("orange") -> Color(0xFFF97316)
            clean.contains("blue") -> Color(0xFF38BDF8)
            clean.contains("yellow") || clean.contains("amber") -> Color(0xFFFBBF24)
            clean.contains("green") || clean.contains("emerald") -> Color(0xFF34D399)
            clean.contains("purple") || clean.contains("violet") -> Color(0xFFA855F7)
            clean.contains("red") || clean.contains("coral") -> Color(0xFFF87171)
            clean.contains("teal") || clean.contains("cyan") -> Color(0xFF2DD4BF)
            clean.contains("indigo") -> Color(0xFF818CF8)
            else -> when (index % 4) {
                0 -> Color(0xFFF97316)
                1 -> Color(0xFF38BDF8)
                2 -> Color(0xFF34D399)
                else -> Color(0xFFA855F7)
            }
        }
    }
    return when {
        clean.contains("orange") -> Color(0xFFFFB74D) // Top battery yellow-orange
        clean.contains("blue") -> Color(0xFF64B5F6)   // Bottom battery sky blue
        clean.contains("yellow") || clean.contains("amber") -> Color(0xFFFFD54F)
        clean.contains("green") || clean.contains("emerald") -> Color(0xFF81C784)
        clean.contains("purple") || clean.contains("violet") -> Color(0xFFBA68C8)
        clean.contains("red") || clean.contains("coral") -> Color(0xFFE57373)
        clean.contains("teal") || clean.contains("cyan") -> Color(0xFF4DD0E1)
        clean.contains("indigo") -> Color(0xFF7986CB)
        else -> when (index % 4) {
            0 -> Color(0xFFFFB74D)
            1 -> Color(0xFF64B5F6)
            2 -> Color(0xFF81C784)
            else -> Color(0xFFBA68C8)
        }
    }
}

/**
 * Visual Concept Diagram — renders an interactive generative schematic diagram
 * (e.g. cylinder/layers, annotated left/right poles and processes, SVG, or Mermaid)
 * matching the approved design specification.
 */
@Composable
fun VisualConceptDiagramBlock(
    diagram: LessonDiagram,
    modifier: Modifier = Modifier
) {
    if (!diagram.rawSvg.isNullOrBlank()) {
        SvgDiagramCard(rawCode = diagram.rawSvg, modifier = modifier)
        return
    }
    if (!diagram.rawMermaid.isNullOrBlank()) {
        MermaidDiagramCard(rawCode = diagram.rawMermaid, modifier = modifier)
        return
    }

    when (diagram.type) {
        "battery" -> BatteryConceptSchematic(diagram = diagram, modifier = modifier)
        "engine" -> EngineConceptSchematic(diagram = diagram, modifier = modifier)
        "cpu" -> CpuConceptSchematic(diagram = diagram, modifier = modifier)
        "network" -> NetworkConceptSchematic(diagram = diagram, modifier = modifier)
        "cycle" -> CycleConceptSchematic(diagram = diagram, modifier = modifier)
        else -> HorizontalPipelineDiagram(diagram = diagram, modifier = modifier)
    }
}

@Composable
fun HorizontalPipelineDiagram(
    diagram: LessonDiagram,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OpenFieldBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 16.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (diagram.title.isNotBlank() && diagram.title != "Concept Diagram") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = OpenFieldPrimaryBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = diagram.title,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = OpenFieldNavyText
                        )
                    )
                }
            }

            // Horizontal Pipeline Flow
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Input Stages
                diagram.leftLabels.forEach { (label, desc) ->
                    PipelineStageCard(
                        title = label,
                        description = desc,
                        badge = "INPUT",
                        accent = OpenFieldPrimaryBlue,
                        modifier = Modifier.width(130.dp)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = OpenFieldPrimaryBlue.copy(alpha = 0.5f),
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Core Processing Stages
                val segments = if (diagram.centerSegments.isNotEmpty()) diagram.centerSegments else listOf(
                    DiagramSegment("Process", "orange")
                )
                segments.forEachIndexed { idx, seg ->
                    val color = parseDiagramColor(seg.color, idx)
                    PipelineStageCard(
                        title = seg.label,
                        description = seg.description.ifBlank { null },
                        badge = if (segments.size > 1) "STAGE ${idx + 1}" else "PROCESS",
                        accent = color,
                        modifier = Modifier.width(130.dp)
                    )
                    if (idx < segments.lastIndex || diagram.rightLabels.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = OpenFieldPrimaryBlue.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Output Stages
                diagram.rightLabels.forEachIndexed { idx, (label, desc) ->
                    PipelineStageCard(
                        title = label,
                        description = desc,
                        badge = "OUTPUT",
                        accent = OpenFieldEmerald,
                        modifier = Modifier.width(130.dp)
                    )
                    if (idx < diagram.rightLabels.lastIndex) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = OpenFieldPrimaryBlue.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PipelineStageCard(
    title: String,
    description: String?,
    badge: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val isDark = LocalCruxPalette.current.isDark
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = if (isDark) 0.16f else 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = if (isDark) 0.45f else 0.35f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = accent
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    ),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = OpenFieldNavyText
                ),
                maxLines = 2
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 10.sp,
                        color = OpenFieldSecondaryText,
                        lineHeight = 13.sp
                    ),
                    maxLines = 3
                )
            }
        }
    }
}

@Composable
fun BatteryConceptSchematic(
    diagram: LessonDiagram,
    modifier: Modifier = Modifier
) {
    val isDark = LocalCruxPalette.current.isDark
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OpenFieldBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Polarity labels for left side:
            val topPole = diagram.leftLabels.firstOrNull { it.first.contains("positive", true) || it.first.contains("+") }
                ?: ("Positive (+)" to null)

            val bottomPole = diagram.leftLabels.firstOrNull { it.first.contains("negative", true) || it.first.contains("-") }
                ?: ("Negative (-)" to null)

            // Right side labels:
            val topReaction = diagram.rightLabels.firstOrNull {
                it.first.contains("chemical", true) || it.first.contains("react", true) || it.first.contains("electron", true)
            } ?: diagram.rightLabels.getOrNull(0) ?: ("Chemical reaction" to "creates electrons")

            val bottomOutput = diagram.rightLabels.firstOrNull {
                it.first.contains("output", true) || it.first.contains("electric", true) || it.first.contains("power", true)
            } ?: (if (diagram.rightLabels.size > 1) diagram.rightLabels[1] else null) ?: ("Electrical energy output" to "powers your device")

            val bodyHeight = 124.dp
            val halfHeight = 62.dp

            // Main Diagram Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Column: Polarity / Origin Labels (aligned with battery top/bottom halves)
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .weight(1f)
                        .height(bodyHeight)
                ) {
                    // Top Pole (Positive (+)) centered with top half
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(halfHeight),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = topPole.first,
                                textAlign = TextAlign.End,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = OpenFieldNavyText
                                )
                            )
                            if (!topPole.second.isNullOrBlank()) {
                                Text(
                                    text = topPole.second!!,
                                    textAlign = TextAlign.End,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 10.5.sp,
                                        color = OpenFieldSecondaryText
                                    )
                                )
                            }
                        }
                    }

                    // Bottom Pole (Negative (-)) centered with bottom half
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(halfHeight),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = bottomPole.first,
                                textAlign = TextAlign.End,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = OpenFieldNavyText
                                )
                            )
                            if (!bottomPole.second.isNullOrBlank()) {
                                Text(
                                    text = bottomPole.second!!,
                                    textAlign = TextAlign.End,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 10.5.sp,
                                        color = OpenFieldSecondaryText
                                    )
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                // Center Column: Visual Battery Cylinder
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // Terminal Knob on top
                    Box(
                        modifier = Modifier
                            .width(22.dp)
                            .height(6.dp)
                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                            .background(if (isDark) Color(0xFF64748B) else Color(0xFF90A4AE))
                    )
                    // Battery Body
                    Box(
                        modifier = Modifier
                            .width(66.dp)
                            .height(bodyHeight)
                            .clip(RoundedCornerShape(8.dp))
                            .border(2.dp, if (isDark) Color(0xFF64748B) else OpenFieldNavyText, RoundedCornerShape(8.dp))
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Top half: warm orange/gold
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .background(if (isDark) Color(0xFFF97316) else Color(0xFFFFA533))
                            )
                            // Divider line
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(if (isDark) Color(0xFF0F172A) else OpenFieldNavyText.copy(alpha = 0.35f))
                            )
                            // Bottom half: sky blue
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .background(if (isDark) Color(0xFF38BDF8) else Color(0xFF56A9F7))
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                // Right Column: Reaction / Function Labels (aligned with battery top/bottom halves)
                Column(
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .weight(1.35f)
                        .height(bodyHeight)
                ) {
                    // Top Reaction centered with top half
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(halfHeight),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(
                                text = topReaction.first,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = OpenFieldNavyText,
                                    lineHeight = 16.sp
                                )
                            )
                            val desc = topReaction.second
                            if (!desc.isNullOrBlank()) {
                                Text(
                                    text = if (desc.startsWith("(") && desc.endsWith(")")) desc else "($desc)",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 10.5.sp,
                                        color = OpenFieldSecondaryText,
                                        lineHeight = 14.sp
                                    )
                                )
                            }
                        }
                    }

                    // Bottom Output centered with bottom half
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(halfHeight),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(
                                text = bottomOutput.first,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = OpenFieldNavyText,
                                    lineHeight = 16.sp
                                )
                            )
                            val desc = bottomOutput.second
                            if (!desc.isNullOrBlank()) {
                                Text(
                                    text = if (desc.startsWith("(") && desc.endsWith(")")) desc else "($desc)",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 10.5.sp,
                                        color = OpenFieldSecondaryText,
                                        lineHeight = 14.sp
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EngineConceptSchematic(
    diagram: LessonDiagram,
    modifier: Modifier = Modifier
) {
    val isDark = LocalCruxPalette.current.isDark
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OpenFieldBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 18.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Air,
                    contentDescription = null,
                    tint = OpenFieldPrimaryBlue,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = diagram.title.ifBlank { "Jet Engine Propulsion Architecture" },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = OpenFieldNavyText
                    )
                )
            }

            val intake = diagram.leftLabels.firstOrNull()
            val intakeName = intake?.first ?: "INTAKE"
            val intakeRole = intake?.second ?: "Cold Air"

            val compressor = diagram.centerSegments.firstOrNull()
            val compressorName = compressor?.label ?: "COMPRESS"
            val compressorRole = compressor?.description?.ifBlank { "High Press" } ?: "High Press"

            val combustor = if (diagram.centerSegments.size > 1) diagram.centerSegments[1] else null
            val combustorName = combustor?.label ?: "COMBUSTION"
            val combustorRole = combustor?.description?.ifBlank { "Fuel Burn" } ?: "Fuel Burn"

            val exhaust = diagram.rightLabels.firstOrNull()
            val exhaustName = exhaust?.first ?: "TURBINE/NOZZLE"
            val exhaustRole = exhaust?.second ?: "Thrust"

            // Cross-Sectional Propulsion Chamber (Intake -> Compressor -> Combustor -> Turbine -> Nozzle)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = OpenFieldSecondaryBackground,
                border = BorderStroke(1.dp, OpenFieldCardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "AERODYNAMIC PROPULSION CROSS-SECTION",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = OpenFieldSecondaryText,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            fontSize = 10.sp
                        )
                    )

                    // Continuous horizontal engine flow chamber
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isDark) Color(0xFF0E0E10) else Color.White)
                            .border(1.dp, if (isDark) Color(0xFF334155) else OpenFieldCardBorder, RoundedCornerShape(8.dp)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Stage 1: Air Intake (Cold Atmospheric Air)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(if (isDark) Color(0xFF0369A1).copy(alpha = 0.25f) else Color(0xFFE0F2FE))
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(intakeName.take(10).uppercase(), style = MaterialTheme.typography.labelSmall.copy(color = if (isDark) Color(0xFF38BDF8) else Color(0xFF0369A1), fontWeight = FontWeight.Bold, fontSize = 8.5.sp), textAlign = TextAlign.Center)
                                Text(intakeRole.take(12), style = MaterialTheme.typography.bodySmall.copy(color = if (isDark) Color(0xFFBAE6FD) else Color(0xFF0C4A6E), fontSize = 7.5.sp), textAlign = TextAlign.Center)
                            }
                        }
                        Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(if (isDark) Color(0xFF1E293B) else Color(0xFFCBD5E1)))

                        // Stage 2: Compressor (High Pressure Spool)
                        Box(
                            modifier = Modifier
                                .weight(1.2f)
                                .fillMaxHeight()
                                .background(if (isDark) Color(0xFF0D9488).copy(alpha = 0.25f) else Color(0xFFE0F7FA))
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(compressorName.take(10).uppercase(), style = MaterialTheme.typography.labelSmall.copy(color = if (isDark) Color(0xFF2DD4BF) else Color(0xFF006064), fontWeight = FontWeight.Bold, fontSize = 8.5.sp), textAlign = TextAlign.Center)
                                Text(compressorRole.take(12), style = MaterialTheme.typography.bodySmall.copy(color = if (isDark) Color(0xFF99F6E4) else Color(0xFF00838F), fontSize = 7.5.sp), textAlign = TextAlign.Center)
                            }
                        }
                        Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(if (isDark) Color(0xFF1E293B) else Color(0xFFCBD5E1)))

                        // Stage 3: Combustion Chamber (Fuel Ignition / Burner Core)
                        Box(
                            modifier = Modifier
                                .weight(1.4f)
                                .fillMaxHeight()
                                .background(if (isDark) Color(0xFFC2410C).copy(alpha = 0.25f) else Color(0xFFFFEDD5))
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(combustorName.take(12).uppercase(), style = MaterialTheme.typography.labelSmall.copy(color = if (isDark) Color(0xFFFB923C) else Color(0xFFC2410C), fontWeight = FontWeight.Bold, fontSize = 8.5.sp), textAlign = TextAlign.Center)
                                Text(combustorRole.take(12), style = MaterialTheme.typography.bodySmall.copy(color = if (isDark) Color(0xFFFED7AA) else Color(0xFF9A3412), fontSize = 7.5.sp), textAlign = TextAlign.Center)
                            }
                        }
                        Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(if (isDark) Color(0xFF1E293B) else Color(0xFFCBD5E1)))

                        // Stage 4: Turbine & Exhaust Nozzle (High-Velocity Expansion)
                        Box(
                            modifier = Modifier
                                .weight(1.3f)
                                .fillMaxHeight()
                                .background(if (isDark) Color(0xFF7E22CE).copy(alpha = 0.25f) else Color(0xFFF3E8FF))
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(exhaustName.take(14).uppercase(), style = MaterialTheme.typography.labelSmall.copy(color = if (isDark) Color(0xFFC084FC) else Color(0xFF7E22CE), fontWeight = FontWeight.Bold, fontSize = 8.sp), textAlign = TextAlign.Center)
                                Text(exhaustRole.take(12), style = MaterialTheme.typography.bodySmall.copy(color = if (isDark) Color(0xFFE9D5FF) else Color(0xFF581C87), fontSize = 7.5.sp), textAlign = TextAlign.Center)
                            }
                        }
                    }

                    // Annotations and stages
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("← Airflow In", style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldPrimaryBlue, fontWeight = FontWeight.Medium, fontSize = 10.sp))
                        Text("Combustion Core", style = MaterialTheme.typography.bodySmall.copy(color = if (isDark) Color(0xFFFB923C) else Color(0xFFC2410C), fontWeight = FontWeight.Medium, fontSize = 10.sp))
                        Text("Thrust Output →", style = MaterialTheme.typography.bodySmall.copy(color = if (isDark) Color(0xFFC084FC) else Color(0xFF7E22CE), fontWeight = FontWeight.Medium, fontSize = 10.sp))
                    }
                }
            }

            // Stage details from diagram data
            if (diagram.centerSegments.isNotEmpty() || diagram.leftLabels.isNotEmpty() || diagram.rightLabels.isNotEmpty()) {
                val allLabels = (diagram.leftLabels + diagram.rightLabels).distinctBy { it.first.lowercase() }
                if (allLabels.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        allLabels.take(4).forEach { (name, role) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(OpenFieldPrimaryBlue))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, color = OpenFieldNavyText, fontSize = 12.sp)
                                )
                                if (!role.isNullOrBlank()) {
                                    Text(
                                        text = " — $role",
                                        style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 11.5.sp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CpuConceptSchematic(
    diagram: LessonDiagram,
    modifier: Modifier = Modifier
) {
    val isDark = LocalCruxPalette.current.isDark
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OpenFieldBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 18.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Memory,
                    contentDescription = null,
                    tint = OpenFieldPrimaryBlue,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = diagram.title.ifBlank { "Microprocessor Silicon Architecture" },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = OpenFieldNavyText
                    )
                )
            }

            // Silicon Chip Package
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = OpenFieldSecondaryBackground,
                border = BorderStroke(1.5.dp, if (isDark) Color(0xFFEAB308) else Color(0xFFD4AF37)), // Gold pin boundary
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "ON-DIE MICROARCHITECTURE CORES",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = OpenFieldNavyText,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            fontSize = 10.sp
                        )
                    )

                    // 2x2 Silicon Grid
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Control Unit
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isDark) Color(0xFF1E293B) else Color(0xFFEFF6FF),
                            border = BorderStroke(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFBFDBFE)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("CONTROL UNIT", style = MaterialTheme.typography.labelSmall.copy(color = if (isDark) Color(0xFF60A5FA) else Color(0xFF1D4ED8), fontWeight = FontWeight.Bold, fontSize = 10.sp))
                                Text("Fetch & Decode", style = MaterialTheme.typography.bodySmall.copy(color = if (isDark) Color(0xFF93C5FD) else Color(0xFF3B82F6), fontSize = 9.sp))
                            }
                        }

                        // ALU
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isDark) Color(0xFF064E3B).copy(alpha = 0.5f) else Color(0xFFECFDF5),
                            border = BorderStroke(1.dp, if (isDark) Color(0xFF065F46) else Color(0xFFA7F3D0)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("ALU (LOGIC & MATH)", style = MaterialTheme.typography.labelSmall.copy(color = if (isDark) Color(0xFF34D399) else Color(0xFF047857), fontWeight = FontWeight.Bold, fontSize = 10.sp))
                                Text("Execute Instructions", style = MaterialTheme.typography.bodySmall.copy(color = if (isDark) Color(0xFF6EE7B7) else Color(0xFF059669), fontSize = 9.sp))
                            }
                        }
                    }

                    // System Interconnect Bus (gold line)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (isDark) Color(0xFF451A03).copy(alpha = 0.6f) else Color(0xFFFEF3C7))
                            .border(1.dp, if (isDark) Color(0xFF78350F) else Color(0xFFFDE68A), RoundedCornerShape(3.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "◄── SYSTEM DATA INTERCONNECT BUS ──►",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (isDark) Color(0xFFFCD34D) else Color(0xFF92400E),
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Registers / Cache
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isDark) Color(0xFF3B0764).copy(alpha = 0.5f) else Color(0xFFFAF5FF),
                            border = BorderStroke(1.dp, if (isDark) Color(0xFF581C87) else Color(0xFFE9D5FF)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("REGISTERS & CACHE", style = MaterialTheme.typography.labelSmall.copy(color = if (isDark) Color(0xFFC084FC) else Color(0xFF6D28D9), fontWeight = FontWeight.Bold, fontSize = 10.sp))
                                Text("High-Speed SRAM", style = MaterialTheme.typography.bodySmall.copy(color = if (isDark) Color(0xFFE9D5FF) else Color(0xFF7C3AED), fontSize = 9.sp))
                            }
                        }

                        // Clock / Memory Controller
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isDark) Color(0xFF451A03).copy(alpha = 0.4f) else Color(0xFFFFFBEB),
                            border = BorderStroke(1.dp, if (isDark) Color(0xFF78350F) else Color(0xFFFDE68A)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("I/O & BUS CONTROLLER", style = MaterialTheme.typography.labelSmall.copy(color = if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309), fontWeight = FontWeight.Bold, fontSize = 10.sp))
                                Text("RAM Interconnect", style = MaterialTheme.typography.bodySmall.copy(color = if (isDark) Color(0xFFFDE68A) else Color(0xFF78350F), fontSize = 9.sp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NetworkConceptSchematic(
    diagram: LessonDiagram,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OpenFieldBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 18.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Lan,
                    contentDescription = null,
                    tint = OpenFieldPrimaryBlue,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = diagram.title.ifBlank { "Network Protocol & Packet Routing" },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = OpenFieldNavyText
                    )
                )
            }

            // 3-Node Topology: Client -> Gateway/Router -> Host Server
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(OpenFieldSecondaryBackground)
                    .border(1.dp, OpenFieldCardBorder, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Node 1: Client
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF2563EB)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("CLI", style = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Client Node", style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldNavyText, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
                }

                // Packet Flow 1
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text("[SYN/DATA] →", style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFF0284C7), fontSize = 9.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold))
                    Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(Color(0xFFCBD5E1)))
                }

                // Node 2: Router / Gateway
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF7C3AED)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("ROUT", style = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 9.sp))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("IP Router", style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldNavyText, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
                }

                // Packet Flow 2
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text("→ [ACK/RES]", style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFF16A34A), fontSize = 9.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold))
                    Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(Color(0xFFCBD5E1)))
                }

                // Node 3: Server
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF059669)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("SRV", style = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Dest Server", style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldNavyText, fontWeight = FontWeight.SemiBold, fontSize = 10.sp))
                }
            }
        }
    }
}

@Composable
fun CycleConceptSchematic(
    diagram: LessonDiagram,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OpenFieldBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 18.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Sync,
                    contentDescription = null,
                    tint = OpenFieldEmerald,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = diagram.title.ifBlank { "Biochemical Transformation Cycle" },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = OpenFieldNavyText
                    )
                )
            }

            val inputLabel = diagram.leftLabels.firstOrNull()?.first
                ?: diagram.centerSegments.firstOrNull()?.label
                ?: "Inputs & Reactants"
            val inputSub = diagram.leftLabels.firstOrNull()?.second
                ?: diagram.centerSegments.firstOrNull()?.description
                ?: ""

            val coreLabel = if (diagram.centerSegments.size > 1) diagram.centerSegments[1].label
                else diagram.centerSegments.firstOrNull()?.label ?: "CYCLE"

            val outputLabel = diagram.rightLabels.firstOrNull()?.first
                ?: diagram.centerSegments.lastOrNull()?.label
                ?: "Outputs & Products"
            val outputSub = diagram.rightLabels.firstOrNull()?.second
                ?: diagram.centerSegments.lastOrNull()?.description
                ?: ""

            // Loop Process: Inputs -> Catalytic Core -> Products
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF064E3B).copy(alpha = 0.08f))
                    .border(1.dp, Color(0xFF059669).copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(horizontalAlignment = Alignment.Start, modifier = Modifier.weight(1f)) {
                    Text("INPUTS", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldAmber, fontWeight = FontWeight.Bold, fontSize = 10.sp))
                    Text(inputLabel, style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldNavyText, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp))
                    if (inputSub.isNotBlank()) {
                        Text(inputSub, style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 9.5.sp))
                    }
                }

                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF10B981)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(coreLabel.take(8).uppercase(), style = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 9.sp), textAlign = TextAlign.Center)
                }

                Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1f)) {
                    Text("OUTPUTS", style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldEmerald, fontWeight = FontWeight.Bold, fontSize = 10.sp))
                    Text(outputLabel, style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldNavyText, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp), textAlign = TextAlign.End)
                    if (outputSub.isNotBlank()) {
                        Text(outputSub, style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 9.5.sp), textAlign = TextAlign.End)
                    }
                }
            }
        }
    }
}

/** Historical or sequential timeline milestones. */
@Composable
fun TimelineBlock(
    title: String = "Historical Milestones",
    events: List<LessonTimelineEvent>
) {
    LessonBlockCard(title = title, icon = Icons.Default.Timeline) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            events.forEachIndexed { index, event ->
                Row(verticalAlignment = Alignment.Top) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = OpenFieldPrimaryBlueLight,
                            border = BorderStroke(1.dp, OpenFieldPrimaryBlueBorder)
                        ) {
                            Text(
                                text = event.timeOrPeriod,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = OpenFieldPrimaryBlue,
                                    fontSize = 11.sp
                                ),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (index < events.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(24.dp)
                                    .background(OpenFieldPrimaryBlue.copy(alpha = 0.35f))
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = event.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = OpenFieldNavyText,
                                fontSize = 13.5.sp
                            )
                        )
                        if (event.description.isNotBlank()) {
                            Text(
                                text = event.description,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = OpenFieldSecondaryText,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Mathematical formula and explanatory breakdown. */
@Composable
fun EquationBlock(equation: LessonEquation) {
    LessonBlockCard(title = "Mathematical formulation", icon = Icons.Default.Calculate) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = OpenFieldPrimaryBlueLight,
            border = BorderStroke(1.dp, OpenFieldPrimaryBlueBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = equation.formula,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = OpenFieldPrimaryBlue,
                        fontSize = 16.sp
                    )
                )
            }
        }
        if (equation.explanation.isNotBlank()) {
            MarkdownContent(text = equation.explanation)
        }
    }
}

/** Algorithm execution trace with array elements and pointers. */
@Composable
fun AlgorithmTraceBlock(trace: LessonAlgorithmTrace) {
    LessonBlockCard(title = trace.title, icon = Icons.Default.Terminal) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Horizontal scrollable array cells
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                trace.elements.forEachIndexed { index, elem ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // Top pointer label (if any pointer matches this index)
                        val matchingPointers = trace.pointers.filter { it.value == index }.keys
                        if (matchingPointers.isNotEmpty()) {
                            Text(
                                text = matchingPointers.joinToString(","),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = OpenFieldPrimaryBlue,
                                    fontSize = 9.sp
                                )
                            )
                        } else {
                            Spacer(modifier = Modifier.height(14.dp))
                        }

                        // Cell box
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (matchingPointers.isNotEmpty()) OpenFieldPrimaryBlueLight else OpenFieldSecondaryBackground,
                            border = BorderStroke(1.dp, if (matchingPointers.isNotEmpty()) OpenFieldPrimaryBlue else OpenFieldCardBorder),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = elem,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = OpenFieldNavyText
                                    )
                                )
                            }
                        }

                        // Index label below
                        Text(
                            text = "[$index]",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 9.sp,
                                color = OpenFieldSecondaryText
                            )
                        )
                    }
                }
            }

            if (trace.stepDescription.isNotBlank()) {
                MarkdownContent(text = trace.stepDescription)
            }
        }
    }
}

/** Common misconception or cautionary advice block. */
@Composable
fun WarningBlock(
    title: String = "Common Misconception",
    text: String
) {
    LessonBlockCard(
        title = title,
        icon = Icons.Default.Warning,
        container = OpenFieldWarningBg,
        borderColor = OpenFieldWarning.copy(alpha = 0.35f),
        accent = OpenFieldWarning
    ) {
        MarkdownContent(text = text)
    }
}

/**
 * Master Dynamic Lesson Renderer — renders polymorphic dynamic sections
 * in the exact sequence planned and emitted by Gemma 4 E2B IT.
 */
@Composable
fun DynamicLessonRenderer(
    lesson: StructuredLesson,
    modifier: Modifier = Modifier
) {
    val rawSections = if (lesson.dynamicSections.isNotEmpty()) {
        lesson.dynamicSections
    } else {
        // Fallback: assemble sections from populated fields
        buildList {
            lesson.diagram?.let { add(DynamicLessonSection.Diagram(it)) }
            if (lesson.keyPoints.isNotEmpty()) add(DynamicLessonSection.KeyPoints(points = lesson.keyPoints))
            if (lesson.timelineEvents.isNotEmpty()) add(DynamicLessonSection.Timeline(events = lesson.timelineEvents))
            lesson.equation?.takeIf { it.formula.isNotBlank() }?.let { add(DynamicLessonSection.Equation(it)) }
            lesson.algorithmTrace?.let { add(DynamicLessonSection.AlgorithmTrace(it)) }
            if (lesson.workflowSteps.isNotEmpty()) add(DynamicLessonSection.WorkflowSteps(steps = lesson.workflowSteps))
            else if (lesson.flowSteps.isNotEmpty()) add(DynamicLessonSection.Flow(steps = lesson.flowSteps))
            if (lesson.parts.isNotEmpty() && lesson.diagram == null) add(DynamicLessonSection.Parts(parts = lesson.parts))
            lesson.sections.forEachIndexed { i, s -> add(DynamicLessonSection.ConceptCard(i, s.heading, s.content, s.callout)) }
            if (lesson.practicalExample.isNotBlank()) add(DynamicLessonSection.Example(text = lesson.practicalExample))
            lesson.codeExamples.forEach { add(DynamicLessonSection.Code(it)) }
            if (lesson.compareRows.isNotEmpty()) add(DynamicLessonSection.Compare(lesson.compareHeaders, lesson.compareRows))
            if (lesson.terms.isNotEmpty()) add(DynamicLessonSection.Terms(terms = lesson.terms))
            lesson.warning?.let { add(DynamicLessonSection.Warning(text = it)) }
        }
    }
    // Prevent duplicate presentation of the same information (e.g., WorkflowSteps + Flow, or Diagram + Parts)
    val hasWorkflow = rawSections.any { it is DynamicLessonSection.WorkflowSteps }
    val hasDiagram = rawSections.any { it is DynamicLessonSection.Diagram }
    val seenConceptHeadings = mutableSetOf<String>()
    val seenCodeBlocks = mutableSetOf<String>()
    val sectionsToRender = rawSections.filter { section ->
        when (section) {
            is DynamicLessonSection.Flow -> !hasWorkflow
            is DynamicLessonSection.Parts -> !hasDiagram
            is DynamicLessonSection.ConceptCard -> seenConceptHeadings.add(section.heading.lowercase().trim() + ":" + section.body.take(40).lowercase().trim())
            is DynamicLessonSection.Code -> seenCodeBlocks.add(section.example.code.trim())
            else -> true
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = modifier.fillMaxWidth()) {
        sectionsToRender.forEach { section ->
            when (section) {
                is DynamicLessonSection.Overview -> Unit // Overview is typically displayed in header
                is DynamicLessonSection.Diagram -> VisualConceptDiagramBlock(diagram = section.diagram)
                is DynamicLessonSection.KeyPoints -> KeyPointsBlock(points = section.points)
                is DynamicLessonSection.Timeline -> TimelineBlock(title = section.title, events = section.events)
                is DynamicLessonSection.Equation -> EquationBlock(equation = section.equation)
                is DynamicLessonSection.AlgorithmTrace -> AlgorithmTraceBlock(trace = section.trace)
                is DynamicLessonSection.WorkflowSteps -> DetailedWorkflowBlock(steps = section.steps)
                is DynamicLessonSection.Flow -> FlowDiagramBlock(steps = section.steps)
                is DynamicLessonSection.Parts -> PartsDiagramBlock(topic = lesson.topic, parts = section.parts)
                is DynamicLessonSection.ConceptCard -> ConceptBlock(index = section.index, section = LessonSection(section.heading, section.body, section.callout))
                is DynamicLessonSection.Example -> ExampleBlock(text = section.text)
                is DynamicLessonSection.Code -> CodeExampleBlock(examples = listOf(section.example))
                is DynamicLessonSection.Compare -> CompareTableBlock(headers = section.headers, rows = section.rows)
                is DynamicLessonSection.Terms -> TermsBlock(terms = section.terms)
                is DynamicLessonSection.Warning -> WarningBlock(title = section.title, text = section.text)
                is DynamicLessonSection.Quiz -> Unit // Quizzes are rendered in knowledge checks area
            }
        }
    }
}

/** "In short" — the model's key facts as a clean scannable card matching the reference design. */
@Composable
fun KeyPointsBlock(points: List<String>) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OpenFieldBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 18.dp, vertical = 18.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "In short:",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = OpenFieldNavyText
                )
            )
            points.forEach { point ->
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = OpenFieldNavyText
                        ),
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    InlineMarkdown(
                        text = point,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = OpenFieldNavyText
                        )
                    )
                }
            }
        }
    }
}

/** "How it works" — a vertical process diagram drawn from the model's FLOW steps. */
@Composable
fun FlowDiagramBlock(steps: List<String>) {
    LessonBlockCard(title = "How it works", icon = Icons.Default.AccountTree) {
        Column {
            steps.forEachIndexed { index, step ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = "Step ${index + 1} of ${steps.size}: ${Markdown.toPlainText(step)}"
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(OpenFieldPrimaryBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelMedium.copy(color = Color.White, fontWeight = FontWeight.Bold)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = OpenFieldPrimaryBlueLight,
                        border = BorderStroke(1.dp, OpenFieldPrimaryBlueBorder),
                        modifier = Modifier.weight(1f)
                    ) {
                        InlineMarkdown(
                            text = step,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, color = OpenFieldNavyText),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
                if (index < steps.lastIndex) {
                    Icon(
                        Icons.Default.ArrowDownward,
                        contentDescription = null,
                        tint = OpenFieldPrimaryBlue.copy(alpha = 0.55f),
                        modifier = Modifier
                            .padding(start = 5.dp, top = 3.dp, bottom = 3.dp)
                            .size(18.dp)
                    )
                }
            }
        }
    }
}

/** "Main parts" — a labelled component map built from the model's PART lines. */
@Composable
fun PartsDiagramBlock(topic: String, parts: List<LessonPart>) {
    LessonBlockCard(title = "Main parts", icon = Icons.Default.Widgets) {
        Text(
            text = Markdown.stripInline(topic),
            style = MaterialTheme.typography.labelMedium.copy(color = OpenFieldSecondaryText, fontWeight = FontWeight.Medium)
        )
        parts.withIndex().chunked(2).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
            ) {
                row.forEach { (index, part) ->
                    val accent = partAccents[index % partAccents.size]
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accent.copy(alpha = 0.07f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = part.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = OpenFieldNavyText
                                    )
                                )
                            }
                            if (part.role.isNotBlank()) {
                                InlineMarkdown(
                                    text = part.role,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp, color = OpenFieldSecondaryText)
                                )
                            }
                        }
                    }
                }
                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun ConceptBlock(index: Int, section: LessonSection) {
    Surface(
        shape = CardShape,
        color = OpenFieldBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { heading() }) {
                Surface(shape = RoundedCornerShape(8.dp), color = OpenFieldPrimaryBlueLight) {
                    Text(
                        text = "Concept ${index + 1}",
                        style = MaterialTheme.typography.labelSmall.copy(color = OpenFieldPrimaryBlue, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = section.heading,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.5.sp, color = OpenFieldNavyText)
            )
            MarkdownContent(text = section.content)
        }
    }
}

@Composable
fun ExampleBlock(text: String) {
    LessonBlockCard(
        title = "Everyday example",
        icon = Icons.Default.Lightbulb,
        container = OpenFieldPrimaryBlueLight,
        borderColor = OpenFieldPrimaryBlueBorder
    ) {
        MarkdownContent(text = text)
    }
}

@Composable
fun TermsBlock(terms: List<LessonTerm>) {
    LessonBlockCard(title = "Key terms", icon = Icons.Default.Translate) {
        terms.forEachIndexed { index, term ->
            if (index > 0) HorizontalDivider(color = OpenFieldDivider)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = term.term,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, color = OpenFieldPrimaryBlue)
                )
                if (term.meaning.isNotBlank()) {
                    InlineMarkdown(
                        text = term.meaning,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, color = OpenFieldNavyText)
                    )
                }
            }
        }
    }
}

/** Shows which block the on-device model is currently writing while a lesson streams. */
@Composable
fun LiveWritingIndicator(label: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = OpenFieldSecondaryBackground,
        border = BorderStroke(1.dp, OpenFieldCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TypingIndicator()
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontWeight = FontWeight.Medium)
            )
        }
    }
}

/** Top-of-lesson status: live generation, or a clear "incomplete" notice after a stop/failure. */
@Composable
fun LessonStatusBanner(
    isStreaming: Boolean,
    stopReason: String?,
    onStop: () -> Unit,
    onRegenerate: () -> Unit
) {
    if (isStreaming) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = OpenFieldPrimaryBlueLight,
            border = BorderStroke(1.dp, OpenFieldPrimaryBlueBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = OpenFieldPrimaryBlue, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Writing live on your device",
                    style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldPrimaryBlue, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onStop) { Text("Stop", color = OpenFieldNavyText, fontWeight = FontWeight.SemiBold) }
            }
        }
    } else if (stopReason != null) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = OpenFieldWarningBg,
            border = BorderStroke(1.dp, OpenFieldWarning.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 4.dp)) {
                Text(
                    text = "Incomplete lesson",
                    style = MaterialTheme.typography.titleSmall.copy(color = OpenFieldNavyText, fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "$stopReason It won't be saved.",
                    style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldSecondaryText, fontSize = 12.5.sp)
                )
                TextButton(onClick = onRegenerate) { Text("Regenerate lesson", color = OpenFieldPrimaryBlue, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/** Detailed workflow steps with title + description per step (richer than FlowDiagramBlock). */
@Composable
fun DetailedWorkflowBlock(steps: List<LessonWorkflowStep>) {
    LessonBlockCard(title = "Step-by-step workflow", icon = Icons.Default.AccountTree) {
        steps.forEachIndexed { index, step ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {
                        contentDescription = "Step ${index + 1}: ${step.title}. ${step.description}"
                    },
                verticalAlignment = Alignment.Top
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(OpenFieldPrimaryBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    if (index < steps.lastIndex) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(16.dp)
                                .background(OpenFieldPrimaryBlue.copy(alpha = 0.35f))
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = OpenFieldPrimaryBlueLight,
                    border = BorderStroke(1.dp, OpenFieldPrimaryBlueBorder),
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = if (index < steps.lastIndex) 8.dp else 0.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = step.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = OpenFieldNavyText
                            )
                        )
                        if (step.description.isNotBlank()) {
                            InlineMarkdown(
                                text = step.description,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = OpenFieldSecondaryText
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Code example block with language label and copy button. */
@Composable
fun CodeExampleBlock(examples: List<LessonCodeExample>) {
    val clipboard = LocalClipboardManager.current
    examples.forEach { example ->
        LessonBlockCard(
            title = "Code example",
            icon = Icons.Default.Code,
            container = OpenFieldBackground,
            borderColor = OpenFieldCardBorder,
            accent = OpenFieldPrimaryBlue
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = OpenFieldPrimaryBlueLight
                ) {
                    Text(
                        text = example.language.uppercase(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = OpenFieldPrimaryBlue,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    )
                }
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(example.code)) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = "Copy code",
                        tint = OpenFieldSecondaryText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(OpenFieldSecondaryBackground)
                    .border(1.dp, OpenFieldCardBorder, RoundedCornerShape(10.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = example.code,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        lineHeight = 20.sp,
                        color = OpenFieldNavyText
                    )
                )
            }
        }
    }
}

/** Side-by-side comparison table rendered from VS rows. */
@Composable
fun CompareTableBlock(headers: Pair<String, String>?, rows: List<LessonCompareRow>) {
    LessonBlockCard(title = "Comparison", icon = Icons.AutoMirrored.Filled.CompareArrows) {
        // Header row
        val leftHeader = headers?.first ?: "Option A"
        val rightHeader = headers?.second ?: "Option B"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(OpenFieldPrimaryBlueLight)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.weight(0.35f))
            Text(
                text = leftHeader,
                modifier = Modifier.weight(0.325f),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = OpenFieldPrimaryBlue,
                    fontSize = 12.5.sp
                )
            )
            Text(
                text = rightHeader,
                modifier = Modifier.weight(0.325f),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = OpenFieldPrimaryBlue,
                    fontSize = 12.5.sp
                )
            )
        }
        // Data rows
        rows.forEachIndexed { index, row ->
            val bg = if (index % 2 == 0) OpenFieldBackground else OpenFieldSecondaryBackground
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(bg)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = row.label,
                    modifier = Modifier.weight(0.35f),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        color = OpenFieldSecondaryText
                    )
                )
                InlineMarkdown(
                    text = row.leftValue,
                    modifier = Modifier.weight(0.325f),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = OpenFieldNavyText
                    )
                )
                InlineMarkdown(
                    text = row.rightValue,
                    modifier = Modifier.weight(0.325f),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = OpenFieldNavyText
                    )
                )
            }
            if (index < rows.lastIndex) {
                HorizontalDivider(color = OpenFieldDivider)
            }
        }
    }
}

/** A tutor response (follow-up, simpler explanation, example, summary, feedback) rendered as a lesson card. */
@Composable
fun TutorNoteBlock(note: TutorNote) {
    val icon = when (note.kind) {
        TutorNoteKind.QUESTION -> Icons.AutoMirrored.Filled.HelpOutline
        TutorNoteKind.SIMPLER -> Icons.Default.Psychology
        TutorNoteKind.EXAMPLE -> Icons.Default.Lightbulb
        TutorNoteKind.SUMMARY -> Icons.Default.Summarize
        TutorNoteKind.FEEDBACK -> Icons.Default.EditNote
    }
    LessonBlockCard(title = note.kind.label, icon = icon) {
        if (!note.prompt.isNullOrBlank()) {
            Surface(shape = RoundedCornerShape(10.dp), color = OpenFieldSecondaryBackground, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = note.prompt,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp, color = OpenFieldSecondaryText),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
        when {
            note.text.isNotBlank() -> MarkdownContent(text = note.text)
            note.status == TutorNoteStatus.STREAMING -> TypingIndicator()
        }
        when (note.status) {
            TutorNoteStatus.STOPPED -> Text(
                text = if (note.text.isBlank()) "Stopped before any answer was written." else "Stopped — this answer is incomplete.",
                style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldWarning, fontWeight = FontWeight.Medium)
            )
            TutorNoteStatus.FAILED -> Surface(shape = RoundedCornerShape(10.dp), color = OpenFieldErrorBg, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = OpenFieldError, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "System message: ${note.systemMessage ?: "Something went wrong."}",
                        style = MaterialTheme.typography.bodySmall.copy(color = OpenFieldNavyText)
                    )
                }
            }
            else -> Unit
        }
    }
}
