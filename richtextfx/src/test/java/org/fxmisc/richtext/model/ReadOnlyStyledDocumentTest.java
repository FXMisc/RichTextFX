package org.fxmisc.richtext.model;

import static org.fxmisc.richtext.model.ReadOnlyStyledDocument.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;
import org.reactfx.util.Tuple3;

public class ReadOnlyStyledDocumentTest {
    private static final Void NULL = new Void();
    private static final String TEST_TEXT = 
                "To be, or not to be, that is the question:\n"
               +"Whether 'tis nobler in the mind to suffer\n"
               +"The slings and arrows of outrageous fortune,\n"
               +"Or to take arms against a sea of troubles,";

    /** Short for Void:
     * cannot pass in 'null' since compiler will interpret it as a StyleSpans argument to Paragraph's constructor */
    private static class Void { }

    @Test
    public void testUndo() {
        TextOps<String, String> segOps = SegmentOps.styledTextOps();
        ReadOnlyStyledDocument<String, String, String> doc0 = fromString("", "X", "X", segOps);

        doc0.replace(0, 0, fromString("abcd", "Y", "Y", segOps)).exec((doc1, chng1, pchng1) -> {
            // undo chng1
            doc1.replace(chng1.getPosition(), chng1.getInsertionEnd(), from(chng1.getRemoved())).exec((doc2, chng2, pchng2) -> {
                // we should have arrived at the original document
                assertEquals(doc0, doc2);

                // chng2 should be the inverse of chng1
                assertEquals(chng1.invert(), chng2);
            });
        });
    }

    @Test
    public void testMultiParagraphFromSegment() {
        TextOps<String, Void> segOps = SegmentOps.styledTextOps();
        ReadOnlyStyledDocument<Void, String, Void> doc0 = fromSegment("Foo\nBar", NULL, NULL, segOps);
        assertEquals( 2, doc0.getParagraphCount() );
    }

    @Test
    public void deleteNewlineTest() {
        TextOps<String, Void> segOps = SegmentOps.styledTextOps();
        ReadOnlyStyledDocument<Void, String, Void> doc0 = fromString("Foo\nBar", NULL, NULL, segOps);
        doc0.replace(3, 4, fromString("", NULL, NULL, segOps)).exec((doc1, ch, pch) -> {
            List<? extends Paragraph<Void, String, Void>> removed = pch.getRemoved();
            List<? extends Paragraph<Void, String, Void>> added = pch.getAdded();
            assertEquals(2, removed.size());
            Paragraph<Void, String, Void> p = new Paragraph<>(NULL, segOps, segOps.create("som"), NULL);
            assertEquals(new Paragraph<>(NULL, segOps, "Foo", NULL), removed.get(0));
            assertEquals(new Paragraph<>(NULL, segOps, "Bar", NULL), removed.get(1));
            assertEquals(1, added.size());
            assertEquals(new Paragraph<>(NULL, segOps, "FooBar", NULL), added.get(0));
        });
    }

    @Test
    public void evaluateEmptyTextPosition() {
        TextOps<String, Void> segOps = SegmentOps.styledTextOps();
        ReadOnlyStyledDocument<Void, String, Void> document = fromString("", NULL, NULL, segOps);
        assertEquals(0, document.position(0, 0).toOffset());
        assertEquals(-1, document.position(0, -1).toOffset());
        assertEquals(-1, document.position(0, -1).clamp().toOffset());
        assertEquals(1, document.position(0, 1).toOffset());
        assertEquals(-1, document.position(0, 1).clamp().toOffset()); // This looks like a bug, but that is current behaviour
        assertEquals(1, document.position(1, 0).toOffset());
        assertEquals(1, document.position(1, 0).clamp().toOffset());
        assertThrows(IndexOutOfBoundsException.class, () -> document.position(2, 0).toOffset());
    }

    @Test
    public void evaluatePosition() {
        TextOps<String, Void> segOps = SegmentOps.styledTextOps();
        ReadOnlyStyledDocument<Void, String, Void> document = fromString(TEST_TEXT, NULL, NULL, segOps);
        assertEquals(2, document.position(0, 2).toOffset());
        assertEquals(42, document.position(0, 42).toOffset());
        assertEquals(43, document.position(1, 0).toOffset());
        assertEquals(45, document.position(1, 2).toOffset());
        assertEquals(87, document.position(2, 2).toOffset());
        assertEquals(132, document.position(3, 2).toOffset());
        assertEquals(132, document.position(3, 2).clamp().toOffset());
        assertEquals(172, document.position(3, 42).toOffset()); // End of the line
        assertThrows(IndexOutOfBoundsException.class, () -> document.position(5, 0).toOffset());
        assertThrows(IndexOutOfBoundsException.class, () -> document.position(-1, 0).toOffset());

        // Following is covering current behaviour to avoid breaking, but these are quite strange
        // The clamp is wrong compared to the specification of the method which states: "if the position is beyond the
        // end of a given paragraph, moves the position back to the end of the paragraph", but these are tests meant to
        // define current behaviour. If you ever fix it and see these tests failing, you can fix the tests.
        assertEquals(-1, document.position(0, -1).toOffset());
        assertEquals(-1, document.position(0, -1).clamp().toOffset());
        assertEquals(43, document.position(0, 43).toOffset()); // First paragraph has 42 chars
        assertEquals(43, document.position(0, 43).clamp().toOffset());
        assertEquals(44, document.position(0, 44).toOffset());
        assertEquals(44, document.position(0, 44).clamp().toOffset());
        assertEquals(42, document.position(1, -1).toOffset());
        assertEquals(42, document.position(1, -1).clamp().toOffset());
        assertEquals(173, document.position(4, 0).toOffset()); // There are only 3 paragraphs
        assertEquals(173, document.position(3, 43).toOffset()); // After the end of the line it continues for some reason
        assertEquals(171, document.position(3, 43).clamp().toOffset());
    }

    @Test
    public void replaceTextContent() {
        TextOps<String, Void> segOps = SegmentOps.styledTextOps();
        ReadOnlyStyledDocument<Void, String, Void> document = fromString(TEST_TEXT, NULL, NULL, segOps);
        ReadOnlyStyledDocument<Void, String, Void> replace = fromString(" try to ", NULL, NULL, segOps);
        Tuple3<ReadOnlyStyledDocument<Void, String, Void>, ?, ?> tuple = document.replace(2, 136, replace);
        assertEquals("To try to take arms against a sea of troubles,", tuple._1.getText());
    }

    @Test
    public void testRestyle() {
        // texts
        final String fooBar = "Foo Bar";
        final String and = " and ";
        final String helloWorld = "Hello World";

        // styles
        final String bold = "bold";
        final String empty = "";
        final String italic = "italic";
        TextOps<String, String> segOps = SegmentOps.styledTextOps();

        SimpleEditableStyledDocument<String, String> doc0 = new SimpleEditableStyledDocument<>("", "");

        BiConsumer<String, String> appendStyledText = (text, style) -> {
            ReadOnlyStyledDocument<String, String, String> rosDoc = fromString(text, "", style, segOps);
            doc0.replace(doc0.getLength(), doc0.getLength(), rosDoc);
        };

        appendStyledText.accept(fooBar, bold);
        appendStyledText.accept(and, empty);
        appendStyledText.accept(helloWorld, bold);

        StyleSpans<String> styles = doc0.getStyleSpans(4,  17);
        assertEquals(3, styles.getSpanCount(), "Invalid number of Spans");

        StyleSpans<String> newStyles = styles.mapStyles(style -> italic);
        doc0.setStyleSpans(4, newStyles);

        // assert the new segment structure:
        //  StyledText[text="Foo ", style=bold]
        //  StyledText[text="Bar and Hello", style=italic]
        //  StyledText[text=" World", style=bold]
        StyleSpans<String> spans = doc0.getParagraphs().get(0).getStyleSpans();

        assertEquals(3, spans.getSpanCount());
        assertEquals(bold, spans.getStyleSpan(0).getStyle());
        assertEquals(italic, spans.getStyleSpan(1).getStyle());
        assertEquals(bold, spans.getStyleSpan(2).getStyle());
    }

    // Issue #1322: an empty paragraph starting exactly on a style span boundary must get
    // the style of the span that starts there, whichever span index that is
    @Test
    public void testSetStyleSpansEmptyParagraphOnSpanBoundary() {
        // "ab\n\ncd": the empty paragraph starts at offset 3

        // boundary at span 1
        SimpleEditableStyledDocument<String, String> doc1 = new SimpleEditableStyledDocument<>("", "old");
        doc1.replace(0, 0, fromString("ab\n\ncd", "", "old", SegmentOps.styledTextOps()));
        StyleSpansBuilder<String> b1 = new StyleSpansBuilder<>();
        b1.add("x", 3); b1.add("y", 3);
        doc1.setStyleSpans(0, b1.create());
        assertParagraphStyles(doc1, 0, "x");
        assertParagraphStyles(doc1, 1, "y");
        assertParagraphStyles(doc1, 2, "y");

        // boundary at span 2
        SimpleEditableStyledDocument<String, String> doc2 = new SimpleEditableStyledDocument<>("", "old");
        doc2.replace(0, 0, fromString("ab\n\ncd", "", "old", SegmentOps.styledTextOps()));
        StyleSpansBuilder<String> b2 = new StyleSpansBuilder<>();
        b2.add("w", 1); b2.add("x", 2); b2.add("y", 3);
        doc2.setStyleSpans(0, b2.create());
        assertParagraphStyles(doc2, 0, "w", "x");
        assertParagraphStyles(doc2, 1, "y");
        assertParagraphStyles(doc2, 2, "y");
    }

    private static void assertParagraphStyles(SimpleEditableStyledDocument<String, String> doc, int par, String... styles) {
        StyleSpans<String> spans = doc.getParagraphs().get(par).getStyleSpans();
        assertEquals(styles.length, spans.getSpanCount(), "span count of paragraph " + par);
        for (int i = 0; i < styles.length; i++) {
            assertEquals(styles[i], spans.getStyleSpan(i).getStyle(), "style of span " + i + " in paragraph " + par);
        }
    }

}
