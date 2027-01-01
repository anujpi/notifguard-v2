package com.anuj.notifguard

import com.anuj.notifguard.overlay.suggestedSymbols
import com.anuj.notifguard.ui.components.symbolPath
import com.anuj.notifguard.ui.components.SymbolMark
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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import com.anuj.notifguard.ui.components.Patch
import com.anuj.notifguard.ui.components.PatchCord
import com.anuj.notifguard.ui.components.PickOne
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Segmented
import com.anuj.notifguard.ui.components.SocketCheck
import com.anuj.notifguard.ui.components.SocketMark
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.components.lanePage
import com.anuj.notifguard.ui.components.patch
import com.anuj.notifguard.ui.components.patchSocket
import com.anuj.notifguard.ui.components.rememberLanes
import com.anuj.notifguard.ui.components.rememberPatch
import com.anuj.notifguard.ui.components.singleLane
import com.anuj.notifguard.ui.theme.Board
import com.anuj.notifguard.ui.theme.GreenBoard
import com.anuj.notifguard.ui.theme.LocalBoard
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

    private fun patch(name: String, board: Board, people: Int, crowded: Float) = page(name, board) {
        val patch = rememberPatch(Aura.entries.take(people).mapIndexed { i, a -> PatchCord(i.toLong(), a.cord, group = i == 2, plugged = i != 1) })
        Column(Modifier.fillMaxSize().patch(patch, LocalCamera.current, board.line, board.isLight, { crowded })) {
            Spacer(Modifier.height(280.dp))
            patch.cords.forEachIndexed { i, c ->
                Row(Modifier.padding(start = 24.dp).height((560 / people).coerceAtMost(96).dp)) {
                    NameText(Demo.names[i % 6], Modifier.weight(1f))
                    Spacer(Modifier.size(Patch.SocketRoom, 40.dp).patchSocket(patch, c.id))
                }
            }
        }
    }

    @Test fun patchOne() = patch("parts-patch-1", GreenBoard, 1, 0f)
    @Test fun patchThree() = patch("parts-patch-3", GreenBoard, 3, 0f)
    @Test fun patchEight() = patch("parts-patch-8", GreenBoard, 8, 0f)
    @Test fun patchCrowd() = patch("parts-patch-crowd", YellowBoard, 3, 1f)
    @Test fun patchCrowdHalf() = patch("parts-patch-crowd-half", YellowBoard, 6, 0.5f)

    private fun lanes(name: String, people: Int, only: Boolean = false) = page(name, GreenBoard) {
        val who = List(people) { Contact(it.toLong(), Demo.names[it % 6], aura = Aura.entries[it]) }
        val lanes = if (only) singleLane(who[1].aura.cord, 1) else rememberLanes(who)
        Column(Modifier.fillMaxSize().lanePage(lanes, LocalCamera.current)) {
            Spacer(Modifier.height(200.dp))
            repeat(7) { i ->
                val c = if (only) who[1] else who[(i * 2) % people]
                LaneRow(lanes, Modifier.height(78.dp), stop = lanes.of(c.id), face = { Face(c, 30.dp) }) {
                    Column(Modifier.padding(top = 10.dp, end = 24.dp)) {
                        NameText(c.name, style = androidx.compose.material3.MaterialTheme.typography.titleLarge, maxLines = 1)
                        Note("match at 7, don't be late")
                    }
                }
            }
        }
    }

    @Test fun lanesThree() = lanes("parts-lanes-3", 3)
    @Test fun lanesSeven() = lanes("parts-lanes-7", 7)
    @Test fun lanesOne() = lanes("parts-lanes-only", 3, only = true)

    private fun controls(name: String, board: Board, fontScale: Float? = null) = page(name, board, fontScale) {
        Column(Modifier.padding(top = 44.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ScreenTitle("Controls")
            Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GuardLever(true, {})
            }
            FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlateButton("Save") {}
                PlateButton("Link a recent chat", tone = ButtonTone.FLAT) {}
                PlateButton("Type it in", tone = ButtonTone.TEXT) {}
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
            PickOne(listOf(Choice(0, "Leave them in the shade", "No sound."), Choice(1, "Move them out", "Only in the Quiet box.")), 1, {})
        }
    }

    private fun marks(name: String, board: Board) = page(name, board) {
        Column(Modifier.padding(top = 44.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ScreenTitle("Marks")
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
            // Every offered symbol, as small as it gets, on a list, on a banner, and bare as in the picker.
            listOf(28.dp, 32.dp, 44.dp).forEach { size ->
                FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    suggestedSymbols.forEachIndexed { i, s -> Face(Aura.entries[i % 8].cord, s, size, group = size == 44.dp && i % 2 == 1) }
                }
            }
            FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                suggestedSymbols.forEach { SymbolMark(symbolPath(it)!!, 27.dp, board.ink) }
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
            listOf(t.displayMedium, t.headlineLarge, t.titleLarge, t.titleMedium, t.bodyLarge, t.bodySmall)
                .forEach { Text("College Gang 8:59 pm", style = it, color = GreenBoard.ink, maxLines = 1) }
        }
    }
}
