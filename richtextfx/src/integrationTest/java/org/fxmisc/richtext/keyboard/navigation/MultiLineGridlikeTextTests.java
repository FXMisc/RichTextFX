package org.fxmisc.richtext.keyboard.navigation;

import com.nitorcreations.junit.runners.NestedRunner;
import javafx.geometry.Insets;
import javafx.stage.Stage;
import org.fxmisc.richtext.InlineCssTextArea;
import org.fxmisc.richtext.InlineCssTextAreaAppTest;
import org.fxmisc.richtext.NavigationActions.SelectionPolicy;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

import static javafx.scene.input.KeyCode.DOWN;
import static javafx.scene.input.KeyCode.END;
import static javafx.scene.input.KeyCode.HOME;
import static javafx.scene.input.KeyCode.SHIFT;
import static javafx.scene.input.KeyCode.SHORTCUT;
import static javafx.scene.input.KeyCode.UP;
import static org.fxmisc.richtext.keyboard.navigation.Utils.entityEnd;
import static org.fxmisc.richtext.keyboard.navigation.Utils.entityStart;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(NestedRunner.class)
public class MultiLineGridlikeTextTests extends InlineCssTextAreaAppTest {

    public final String[] lines = {
            "01 02 03 04 05",
            "11 12 13 14 15",
            "21 22 23 24 25",
            "31 32 33 34 35",
            "41 42 43 44 45"
    };

    private int lineStart(int lineIndex) {
        return entityStart(lineIndex, lines);
    }

    private int lineEnd(int lineIndex) {
        return entityEnd(lineIndex, lines, area);
    }

    String fullText = String.join(" ", lines);

    private void moveCaretTo(int position) {
        area.moveTo(position);
    }

    @Override
    public void start(Stage stage) throws Exception {
        super.start(stage);
        area.setWrapText(true);
        area.replaceText(fullText);

        // insures area's text appears exactly as the declaration of `lines`
        stage.setWidth(150);
        area.setStyle(
                "-fx-font-family: monospace;" +
                        "-fx-font-size: 12pt;"
        );
    }

    public class When_A_Long_Word_Wraps {

        private int firstWrap(String text) {
            interact(() -> {
                area.replaceText(text);
                area.moveTo(0);
            });
            assertTrue(area.getParagraphLinesCount(0) > 1);

            int nextLine = 1;
            while (nextLine < text.length() && area.lineIndex(0, nextLine) == 0) nextLine++;
            assertTrue(nextLine < text.length());
            return nextLine;
        }

        @Test
        public void shift_end_selects_the_last_character_and_stays_on_the_same_line() {
            for (String character : new String[] { "W", "\uD83D\uDE00", "e\u0301" }) {
                String text = character.repeat(80);
                int end = firstWrap(text);
                assertEquals(0, end % character.length());
                interact(() -> area.moveTo(character.length()));
                double y = area.getCaretBounds().get().getMinY();

                press(SHIFT).type(END).release(SHIFT);

                assertEquals(y, area.getCaretBounds().get().getMinY(), 1.0);
                assertEquals(character.length(), area.getAnchor());
                assertEquals(text.substring(character.length(), end), area.getSelectedText());
                assertEquals(0, area.getCurrentLineStartInParargraph());
                press(SHIFT).type(END).release(SHIFT);
                assertEquals(end, area.getCaretPosition());
                type(HOME);
                assertEquals(0, area.getCaretPosition());
            }
        }

        @Test
        public void shift_end_reaches_the_last_glyph_of_a_flag() {
            String flag = "\uD83C\uDDFF\uD83C\uDDE6";
            interact(() -> {
                area.setStyle("-fx-font-size: 15px; -fx-font-family: Monospaced;");
                area.setPadding(new Insets(0, area.getWidth() - 42, 0, 0));
            });
            firstWrap(flag.repeat(7));

            press(SHIFT).type(END).release(SHIFT);
            int end = area.getCaretPosition();
            assertTrue(end > 0 && end < area.getLength());
            var caret = area.getCaretSelectionBind().getUnderlyingCaret();
            double wrappedX = caret.getLayoutBounds().getMinX();

            interact(() -> area.setWrapText(false));
            double unwrappedX = caret.getLayoutBounds().getMinX();
            interact(() -> area.moveTo(end));
            double directX = caret.getLayoutBounds().getMinX();
            assertEquals(directX, wrappedX, 1.0);
            assertEquals(directX, unwrappedX, 1.0);
        }

        @Test
        public void shift_end_after_reflow_draws_the_caret_on_the_last_line_of_a_styled_flag() {
            String flag = "\uD83C\uDDFF\uD83C\uDDE6";
            interact(() -> {
                area.setStyle("-fx-font-size: 15px; -fx-font-family: Monospaced;");
                area.setPadding(new Insets(0, area.getWidth() - 42, 0, 0));
                area.replaceText(flag.repeat(7));
                area.setStyle(0, 2, "-fx-fill: red;");
                area.moveTo(0);
            });
            press(SHIFT).type(END).release(SHIFT);

            interact(() -> area.setPadding(new Insets(0, area.getWidth() - 27, 0, 0)));
            press(SHIFT).type(END).release(SHIFT);

            int start = area.getCurrentLineStartInParargraph();
            double y = area.getCaretBounds().get().getMinY();
            assertEquals(0, area.getSelectedText().length() % flag.length());
            interact(() -> area.moveTo(start));
            assertEquals(y, area.getCaretBounds().get().getMinY(), 1.0);
        }

        @Test
        public void end_and_moving_to_the_next_line_start_share_an_offset() {
            int end = firstWrap("W".repeat(80));

            type(END);

            assertEquals(end, area.getCaretPosition());
            assertEquals(0, area.getCurrentLineStartInParargraph());
            interact(() -> area.moveTo(end));
            assertEquals(end, area.getCurrentLineStartInParargraph());
        }

        @Test
        public void line_end_stays_on_the_same_line_when_the_caret_is_out_of_view() {
            firstWrap("W".repeat(80) + "\nline".repeat(200));
            interact(() -> area.showParagraphAtTop(150));
            interact(() -> {
                assertFalse(area.getParagraphBoundsOnScreen(0).isPresent());

                area.lineEnd(SelectionPolicy.CLEAR);

                assertEquals(0, area.getCurrentLineStartInParargraph());
            });
        }

        @Test
        public void caret_bounds_change_when_only_the_visual_line_changes() {
            int end = firstWrap("W".repeat(80));
            List<Double> minY = new ArrayList<>();
            interact(() -> {
                area.lineEnd(SelectionPolicy.CLEAR);
                area.caretBoundsProperty().addListener((ob, ov, nv) -> nv.ifPresent(b -> minY.add(b.getMinY())));
            });
            double lineEndY = area.getCaretBounds().get().getMinY();

            interact(() -> area.moveTo(end));

            assertEquals(1, minY.size());
            assertTrue(minY.get(0) > lineEndY);
            assertEquals(minY.get(0), area.getCaretBounds().get().getMinY(), 0.0);
        }

        @Test
        public void deselect_keeps_the_caret_at_the_line_end() {
            int end = firstWrap("W".repeat(80));
            interact(() -> area.lineEnd(SelectionPolicy.ADJUST));
            assertEquals(end, area.getSelection().getLength());

            interact(() -> area.deselect());

            assertEquals(0, area.getSelection().getLength());
            assertEquals(end, area.getCaretPosition());
            assertEquals(0, area.getCurrentLineStartInParargraph());
        }

        @Test
        public void editing_another_paragraph_keeps_the_caret_at_the_line_end() {
            int end = firstWrap("W".repeat(80) + "\nlast");
            interact(() -> {
                InlineCssTextArea clone = new InlineCssTextArea(area.getContent());
                area.lineEnd(SelectionPolicy.CLEAR);

                clone.appendText(" line");
                assertEquals(end, area.getCaretPosition());
                assertEquals(0, area.getCurrentLineStartInParargraph());

                clone.insertText(0, "first\n");
                assertEquals(1, area.getCurrentParagraph());
                assertEquals(end, area.getCaretColumn());
                assertEquals(0, area.getCurrentLineStartInParargraph());
            });
        }

        @Test
        public void editing_the_same_paragraph_moves_the_caret_off_the_line_end() {
            int end = firstWrap("W".repeat(80));
            interact(() -> {
                InlineCssTextArea clone = new InlineCssTextArea(area.getContent());
                area.lineEnd(SelectionPolicy.CLEAR);

                clone.appendText("W");

                assertEquals(end, area.getCaretPosition());
                assertEquals(end, area.getCurrentLineStartInParargraph());
            });
        }
    }

    public class When_No_Modifiers_Pressed {

        @Test
        public void up_moves_caret_to_previous_line() {
            moveCaretTo(lineStart(2));
            assertTrue(area.getSelectedText().isEmpty());

            type(UP);

            assertEquals(lineStart(1), area.getCaretPosition());
            assertTrue(area.getSelectedText().isEmpty());
        }

        @Test
        public void down_moves_caret_to_next_line() {
            moveCaretTo(lineStart(1));
            assertTrue(area.getSelectedText().isEmpty());

            type(DOWN);

            assertEquals(lineStart(2), area.getCaretPosition());
            assertTrue(area.getSelectedText().isEmpty());
        }

        @Test
        public void home_moves_caret_to_start_of_current_line() {
            moveCaretTo(lineEnd(1));
            assertTrue(area.getSelectedText().isEmpty());

            type(HOME);

            assertEquals(lineStart(1), area.getCaretPosition());
            assertTrue(area.getSelectedText().isEmpty());
        }

        @Test
        public void end_moves_caret_to_end_of_current_line() {
            moveCaretTo(lineStart(1));
            assertTrue(area.getSelectedText().isEmpty());

            type(END);

            assertEquals(lineEnd(1), area.getCaretPosition());
            assertTrue(area.getSelectedText().isEmpty());
        }

    }

    public class When_Shortcut_Is_Pressed {

        @Before
        public void setup() {
            press(SHORTCUT);
        }

        @Test
        public void up_does_not_move_caret() {
            assertTrue(area.getSelectedText().isEmpty());
            moveCaretTo(lineStart(2));

            type(UP);

            assertEquals(lineStart(2), area.getCaretPosition());
            assertTrue(area.getSelectedText().isEmpty());
        }

        @Test
        public void down_does_not_move_caret() {
            assertTrue(area.getSelectedText().isEmpty());
            moveCaretTo(lineStart(2));

            type(DOWN);

            assertEquals(lineStart(2), area.getCaretPosition());
            assertTrue(area.getSelectedText().isEmpty());
        }

        @Test
        public void home_moves_caret_to_start_of_current_paragraph() {
            moveCaretTo(lineStart(2));
            assertTrue(area.getSelectedText().isEmpty());

            type(HOME);

            assertEquals(0, area.getCaretPosition());
            assertTrue(area.getSelectedText().isEmpty());
        }

        @Test
        public void end_moves_caret_to_end_of_current_paragraph() {
            moveCaretTo(lineStart(1));
            assertTrue(area.getSelectedText().isEmpty());

            type(END);

            assertEquals(area.getLength(), area.getCaretPosition());
            assertTrue(area.getSelectedText().isEmpty());
        }

    }

    public class When_Shift_Is_Pressed {

        @Before
        public void setup() {
            press(SHIFT);
        }

        @Test
        public void up() {
            moveCaretTo(lineStart(2));
            assertTrue(area.getSelectedText().isEmpty());

            type(UP);

            assertEquals(lineStart(1), area.getCaretPosition());
            assertEquals(lines[1] + " ", area.getSelectedText());
        }

        @Test
        public void down() {
            moveCaretTo(lineStart(1));
            assertTrue(area.getSelectedText().isEmpty());

            type(DOWN);

            assertEquals(lineStart(2), area.getCaretPosition());
            assertEquals(lines[1] + " ", area.getSelectedText());
        }

        @Test
        public void home_selects_up_to_the_start_of_current_line() {
            moveCaretTo(lineEnd(1));
            assertTrue(area.getSelectedText().isEmpty());

            type(HOME);

            assertEquals(lineStart(1), area.getCaretPosition());
            assertEquals(lines[1], area.getSelectedText());
        }

        @Test
        public void end_selects_up_to_the_end_of_current_line() {
            moveCaretTo(lineStart(1));
            assertTrue(area.getSelectedText().isEmpty());

            type(END);

            assertEquals(lineEnd(1), area.getCaretPosition());
            assertEquals(lines[1], area.getSelectedText());
        }

    }

    public class When_Shortcut_And_Shift_Pressed {

        @Before
        public void setup() {
            press(SHORTCUT, SHIFT);
        }

        @Test
        public void up_does_not_move_caret() {
            moveCaretTo(lineStart(2));
            assertTrue(area.getSelectedText().isEmpty());

            type(UP);

            assertEquals(lineStart(2), area.getCaretPosition());
            assertTrue(area.getSelectedText().isEmpty());
        }

        @Test
        public void down_does_not_move_caret() {
            moveCaretTo(lineStart(1));
            assertTrue(area.getSelectedText().isEmpty());

            type(DOWN);

            assertEquals(lineStart(1), area.getCaretPosition());
            assertTrue(area.getSelectedText().isEmpty());
        }

        @Test
        public void home_selects_up_to_the_start_of_current_paragraph() {
            moveCaretTo(area.getLength());
            assertTrue(area.getSelectedText().isEmpty());

            type(HOME);

            assertEquals(0, area.getCaretPosition());
            assertEquals(area.getText(), area.getSelectedText());
        }

        @Test
        public void end_selects_up_to_the_end_of_current_paragraph() {
            moveCaretTo(0);
            assertTrue(area.getSelectedText().isEmpty());

            type(END);

            assertEquals(area.getLength(), area.getCaretPosition());
            assertEquals(area.getText(), area.getSelectedText());
        }

    }

}
