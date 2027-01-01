package org.fxmisc.richtext.keyboard.navigation;

import javafx.stage.Stage;
import org.fxmisc.richtext.InlineCssTextAreaAppTest;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.Timeout;

import static javafx.scene.input.KeyCode.DOWN;
import static javafx.scene.input.KeyCode.UP;
import static org.junit.Assert.assertEquals;

public class MultiLineJaggedTextTests extends InlineCssTextAreaAppTest {

    @Rule
    public Timeout globalTimeout = new Timeout(10_000);

    String threeLinesOfText = "Some long amount of text to take up a lot of space in the given area.";

    @Override
    protected double getStageWidth() {
        return 200;
    }

    @Override
    public void start(Stage stage) throws Exception {
        super.start(stage);
        area.replaceText(threeLinesOfText);
        area.setWrapText(true);
        leftClickOnFirstLine(); // makes sure the window has the focus, or the key press goes elsewhere
    }

    @Test
    public void pressing_down_moves_caret_to_next_line() {
        area.moveTo(0);
        assertEquals(0, area.getCaretSelectionBind().getLineIndex().getAsInt());

        push(DOWN);

        assertEquals(1, area.getCaretSelectionBind().getLineIndex().getAsInt());
    }

    @Test
    public void pressing_up_moves_caret_to_previous_line() {
        area.moveTo(area.getLength());
        int lastLineIndex = area.getParagraphLinesCount(0) - 1;
        assertEquals(lastLineIndex, area.getCaretSelectionBind().getLineIndex().getAsInt());

        push(UP);

        assertEquals(lastLineIndex - 1, area.getCaretSelectionBind().getLineIndex().getAsInt());
    }
}
