package com.anuj.notifguard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.ui.components.Alert
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.CameraSocket
import com.anuj.notifguard.ui.components.Chip
import com.anuj.notifguard.ui.components.Choice
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.GuardLever
import com.anuj.notifguard.ui.components.LaneRow
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.PlugAndCord
import com.anuj.notifguard.ui.components.PlugState
import com.anuj.notifguard.ui.components.PlugChoice
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Segmented
import com.anuj.notifguard.ui.components.SocketCheck
import com.anuj.notifguard.ui.components.SocketMark
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.components.cordFan
import com.anuj.notifguard.ui.components.lanePage
import com.anuj.notifguard.ui.components.rememberLanes
import com.anuj.notifguard.ui.theme.Board
import com.anuj.notifguard.ui.theme.GreenBoard
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.YellowBoard
import com.anuj.notifguard.ui.theme.cord
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalLayoutApi::class)
/** Every shared part in every state, to look at after changing one. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class PartsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Composable
    private fun On(board: Board, content: @Composable () -> Unit) = CompositionLocalProvider(LocalBoard provides board) {
        Box(Modifier.fillMaxSize().background(board.ground)) { content(); CameraSocket() }
    }

    private fun page(name: String, board: Board, fontScale: Float? = null, content: @Composable () -> Unit) {
        compose.show(fontScale) { On(board, content) }
        compose.shot(name)
    }

    private fun fan(name: String, board: Board, people: Int, crowded: Float) = page(name, board) {
        val colors = Aura.entries.take(people).map { it.cord }
        Column(Modifier.fillMaxSize().cordFan(colors, LocalCamera.current, 74.dp, 262.dp, { crowded })) {
            Spacer(Modifier.height(280.dp))
            colors.forEachIndexed { i, c ->
                Row(Modifier.padding(start = 24.dp).height(82.dp), verticalAlignment = Alignment.CenterVertically) {
                    NameText(Demo.names[i], Modifier.weight(1f), maxLines = 2)
                    PlugAndCord(c, if (i == 1) PlugState.OUT else PlugState.IN, group = i == 2)
                }
            }
        }
    }

    @Test fun fanThree() = fan("parts-fan-3", GreenBoard, 3, 0f)
    @Test fun fanSix() = fan("parts-fan-6", GreenBoard, 6, 0f)
    @Test fun fanCrowd() = fan("parts-fan-crowd", YellowBoard, 3, 1f)
    @Test fun fanCrowdHalf() = fan("parts-fan-crowd-half", YellowBoard, 3, 0.5f)

    private fun lanes(name: String, people: Int, only: Int? = null) = page(name, GreenBoard) {
        val who = List(people) { Contact(it.toLong(), Demo.names[it], aura = Aura.entries[it]) }
        val lanes = rememberLanes(who)
        Column(Modifier.fillMaxSize().lanePage(lanes, LocalCamera.current, GreenBoard.ground, only)) {
            Spacer(Modifier.height(200.dp))
            repeat(6) { i ->
                val stop = (i * 2) % people
                LaneRow(lanes, Modifier.height(78.dp), stop = stop, only = only, face = { Face(who[stop], 32.dp) }) {
                    Column(Modifier.padding(top = 10.dp, end = 24.dp)) {
                        NameText(who[stop].name, style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                        Note("match at 7, don't be late")
                    }
                }
            }
        }
    }

    @Test fun lanesThree() = lanes("parts-lanes-3", 3)
    @Test fun lanesSix() = lanes("parts-lanes-6", 6)
    @Test fun lanesOne() = lanes("parts-lanes-only", 3, only = 1)

    private fun controls(name: String, board: Board, fontScale: Float? = null) = page(name, board, fontScale) {
        Column(Modifier.padding(top = 44.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ScreenTitle("Controls")
            Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GuardLever(true, {})
            }
            FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlateButton("Save") {}
                PlateButton("Type it in", tone = ButtonTone.LINE) {}
                PlateButton("Delete", tone = ButtonTone.DANGER) {}
                PlateButton("Save", enabled = false) {}
            }
            Segmented(listOf(0 to "Person", 1 to "Group", 2 to "Private"), 0, {}, Modifier.padding(horizontal = 24.dp), setOf(2))
            Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("All", true) {}
                Chip("Rahul", false, dot = Aura.EMBER) {}
                Chip("Aman", false) {}
            }
            Field("", {}, "Search apps", Modifier.padding(horizontal = 24.dp))
            ToggleRow("Show banners", "A plate at the top with who wrote, and where.", true) {}
            ToggleRow("Alarms and reminders", null, false) {}
            PlugChoice(listOf(Choice(0, "Leave them in the shade", "No sound."), Choice(1, "Move them out", "Only in the Quiet box.")), 1, {})
        }
    }

    private fun marks(name: String, board: Board) = page(name, board) {
        Column(Modifier.padding(top = 44.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ScreenTitle("Marks")
            Row(Modifier.height(96.dp).padding(start = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                NameText("Spare cord", Modifier.weight(1f))
                PlugAndCord(WhiteCord, PlugState.OUT, scale = 1.6f)
            }
            Row(Modifier.padding(start = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                NameText("Nothing in it", Modifier.weight(1f))
                PlugAndCord(WhiteCord, PlugState.NONE)
            }
            FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SocketCheck(false)
                SocketCheck(true)
                SocketMark(44.dp, covered = true)
                SocketMark(44.dp, covered = true, open = 0.5f)
                Face(Demo.rahul, 44.dp)
                Face(Demo.aman, 44.dp)
                Face(Demo.college, 44.dp)
                Face(Demo.rahul, 28.dp)
            }
            Alert("Banners can't show", "Drawing over other apps is off.", "Fix", Modifier.padding(horizontal = 24.dp))
            Empty("Nothing here yet", "The next message from Aman stops here.", action = "Add someone")
        }
    }

    @Test fun marksGreen() = marks("parts-marks", GreenBoard)
    @Test fun marksYellow() = marks("parts-marks-yellow", YellowBoard)
    @Test fun controlsGreen() = controls("parts-controls", GreenBoard)
    @Test fun controlsYellow() = controls("parts-controls-yellow", YellowBoard)
    @Test fun controlsLarge() = controls("parts-controls-large", GreenBoard, 1.5f)

    @Test fun type() = page("parts-type", GreenBoard) {
        Column(Modifier.padding(24.dp).padding(top = 30.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val t = androidx.compose.material3.MaterialTheme.typography
            listOf(t.displayLarge, t.displayMedium, t.headlineLarge, t.headlineMedium, t.titleLarge, t.titleMedium, t.bodyLarge, t.bodyMedium, t.bodySmall, t.labelLarge, t.labelMedium)
                .forEach { Text("College Gang 8:59 pm", style = it, color = GreenBoard.ink, maxLines = 1) }
        }
    }
}
