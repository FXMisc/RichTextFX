package org.fxmisc.richtext;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import javafx.beans.Observable;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.IndexRange;
import javafx.scene.shape.ArcTo;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.PathElement;
import javafx.scene.text.HitInfo;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

/**
 * Adds additional API to {@link TextFlow}.
 */
class TextFlowExt extends TextFlow {

    private TextFlowLayout layout;
    /*
     * Rename/Refactor to getLayoutInfo() and delete for JavaFX 25
     * Also delete TextFlowLayout and TextFlowSpan.
     */
    private TextFlowLayout textLayout()
    {
        if ( layout == null ) {
            layout = new TextFlowLayout( this );
        }
        return layout;
    }

    /** Finds the character boundaries of the text in this flow, or null if it still has to be created for that text. */
    private BreakIterator characterIterator;

    {
        getChildren().addListener( (Observable ob) -> characterIterator = null );
    }

    private BreakIterator characterIterator() {
        if ( characterIterator == null ) {
            StringBuilder text = new StringBuilder();
            for ( Node n : getChildrenUnmodifiable() ) if ( n.isManaged() ) {
                // any other node takes up one position, see TextFlowLayout
                text.append( n instanceof Text ? ((Text) n).getText() : "\uFFFC" );
            }
            characterIterator = BreakIterator.getCharacterInstance();
            characterIterator.setText( text.toString() );
        }
        return characterIterator;
    }

    /**
     * Returns the start of the character that the {@code char} at the given index belongs to. This is usually the same
     * index, but some characters consist of more than one {@code char}, e.g. an emoji or a letter with a combining accent.
     */
    int getCharacterStart(int charIdx) {
        BreakIterator iterator = characterIterator();
        if ( charIdx <= 0 || charIdx >= iterator.last() || iterator.isBoundary( charIdx ) ) return charIdx;
        return iterator.preceding( charIdx );
    }

    /**
     * Returns the end (exclusive) of the character that the {@code char} at the given index belongs to.
     * @see #getCharacterStart(int)
     */
    int getCharacterEnd(int charIdx) {
        BreakIterator iterator = characterIterator();
        if ( charIdx < 0 || charIdx >= iterator.last() ) return charIdx;
        return iterator.following( charIdx );
    }

    // index is the last UTF-16 unit before the insertion point.
    PathElement[] trailingCaretShape(int index) {
        // Reflow may have moved the line break away from this offset.
        if (getLineStartPosition(index + 1) != index + 1) return caretShape(index + 1, true);

        int start = getCharacterStart(index);
        if (start == index) return caretShape(index, false);

        // A style boundary can split one character across visual lines.
        start = Math.max(start, getLineStartPosition(index));
        PathElement[] first = caretShape(start, false);
        MoveTo origin = (MoveTo) first[0];

        // The range has five path elements per rectangle. Look only at this line,
        // and allow either direction for the top edge.
        PathElement[] range = rangeShape(start, index + 1);
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        for (int i = 0; i + 1 < range.length; i += 5) {
            MoveTo move = (MoveTo) range[i];
            if (move.getY() != origin.getY()) continue;
            double a = move.getX(), b = ((LineTo) range[i + 1]).getX();
            left = Math.min(left, Math.min(a, b));
            right = Math.max(right, Math.max(a, b));
        }
        if (origin.getX() <= left || origin.getX() >= right) return first;

        // Only move a caret inside a multi-glyph character. A combining mark or
        // variation selector can have a trailing edge outside the selected range.
        double leading = ((MoveTo) caretShape(start, true)[0]).getX();
        double edge = leading < origin.getX() ? right : left;
        for (int i = index; i > start; i--) {
            if (Character.isLowSurrogate(characterIterator().getText().setIndex(i))) i--;
            if (i <= start) break;
            PathElement[] candidate = caretShape(i, false);
            MoveTo point = (MoveTo) candidate[0];
            if (point.getY() == origin.getY() && point.getX() == edge) return candidate;
        }
        return first;
    }

    int getLineCount() {
        return textLayout().getTextLineCount();
    }

    int getLineStartPosition(int charIdx) {
        return textLayout().getTextLine( getLineOfCharacter(charIdx), false ).start();
    }

    int getLineEndPosition(int charIdx) {
        int line = getLineOfCharacter( charIdx );
        int end = textLayout().getTextLine( line, false ).end();
        if ( line < getLineCount() - 1 && end > 0 ) {
            int last = getCharacterStart(end - 1);
            if ( Character.isWhitespace(characterIterator().getText().setIndex(last)) ) return last;
            // A styled node can end partway through a character.
            return getCharacterStart(end);
        }
        return end;
    }

    int getLineOfCharacter(int charIdx) {
        var layout = textLayout();
        return IntStream.range( 0, getLineCount() )
                .filter( l -> charIdx < layout.getTextLine( l, false ).end() )
                .findFirst().orElse( Math.max(0,getLineCount()-1) );
    }

    PathElement[] getRangeShape(IndexRange range) {
        return getRangeShape(range.getStart(), range.getEnd());
    }

    PathElement[] getRangeShape(int from, int to) {
        return rangeShape(from, to);
    }

    /**
     * Note that this doesn't call super.getUnderlineShape in JavaFX 25+
     */
    PathElement[] getUnderlineShape(IndexRange range) {
        return getUnderlineShape(range.getStart(), range.getEnd(), 0, 0, 0);
    }

    /**
     * Note that this doesn't call super.getUnderlineShape in JavaFX 25+
     *
     * @param from The index of the first character.
     * @param to The index of the last character.
     * @param offset The distance below the baseline to draw the underline.
     * @param waveRadius If non-zero, draw a wavy underline with arcs of this radius.
     * @return An array with the PathElement objects which define an
     *         underline from the first to the last character.
     */
    PathElement[] getUnderlineShape(int from, int to, double offset, double waveRadius, double doubleGap) {
        // get a Path for the text underline
        List<PathElement> result = new ArrayList<>();

        PathElement[] shape = rangeShape( from, to );
        // The shape is a closed Path for one or more rectangles AROUND the selected text.
        // shape: [MoveTo origin, LineTo top R, LineTo bottom R, LineTo bottom L, LineTo origin, *]

        boolean doubleLine = (doubleGap > 0.0);
        List<PathElement> result2 = new ArrayList<>();

        // Extract the bottom left and right coordinates for each rectangle to get the underline path.
        for ( int ele = 2; ele < shape.length; ele += 5 )
        {
            LineTo bl = (LineTo) shape[ele+1];
            LineTo br = (LineTo) shape[ele];

            double y = snapSizeY( br.getY() + offset - 2.5 );
            double leftx = snapSizeX( bl.getX() );

            if (waveRadius <= 0) {
                result.add(new MoveTo( leftx, y ));
                result.add(new LineTo( snapSizeX( br.getX() ), y ));
                if (doubleLine) {
                    y += doubleGap;
                    result2.add(new MoveTo( leftx, y ));
                    result2.add(new LineTo( snapSizeX( br.getX() ), y ));
                }
            }
            else {
                // For larger wave radii increase the X radius to stretch out the wave.
                double radiusX = waveRadius > 1 ? waveRadius * 1.25 : waveRadius;
                double rightx = br.getX();
                result.add(new MoveTo( leftx, y ));
                if (doubleLine) {
                    result2.add(new MoveTo( leftx, y+doubleGap ));
                }
                boolean sweep = true;
                while ( leftx < rightx ) {
                    leftx += waveRadius * 2;

                    if (leftx > rightx) {
                        // Since we are drawing the wave in segments, it is necessary to
                        // clip the final arc to avoid over/underflow with larger radii,
                        // so we must compute the y value for the point on the arc where
                        // x = rightx.
                        // To simplify the computation, we translate so that the center of
                        // the arc has x = 0, and the known endpoints have y = 0.
                        double dx = rightx - (leftx - waveRadius);
                        double dxsq = dx * dx;
                        double rxsq = radiusX * radiusX;
                        double rysq = waveRadius * waveRadius;
                        double dy = waveRadius * (Math.sqrt(1 - dxsq/rxsq) - Math.sqrt(1 - rysq/rxsq));

                        if (sweep) y -= dy; else y += dy;
                        leftx = rightx;
                    }
                    result.add(new ArcTo( radiusX, waveRadius, 0.0, leftx, y, false, sweep ));
                    if (doubleLine) {
                        result2.add(new ArcTo( radiusX, waveRadius, 0.0, leftx, y+doubleGap, false, sweep ));
                    }
                    sweep = !sweep;
                }
            }
        }

        if (doubleLine) result.addAll( result2 );

        return result.toArray(new PathElement[0]);
    }

    CharacterHit hitLine(double x, int lineIndex) {
        Rectangle2D r = textLayout().getTextLine( lineIndex, false ).bounds();
        double y = r.getMinY() + r.getHeight() / 2.0;
        return hit( x, y, lineIndex );
    }

    CharacterHit hit(double x, double y) {
        var layout = textLayout();
        int line = IntStream.range( 0, getLineCount() )
                    .filter( l -> y < layout.getTextLine( l, true ).bounds().getMaxY() )
                    .findFirst().orElse( Math.max(0,getLineCount()-1) );
        return hit( x, y, line );
    }

    CharacterHit hit(double x, double y, int line) {

        Rectangle2D lineBounds = textLayout().getTextLine( line, false ).bounds();
        HitInfo hit = hitTest(new Point2D(x, y));
        int charIdx = hit.getCharIndex();

        if (y >= lineBounds.getMaxY()) {
            return CharacterHit.insertionAt(charIdx);
        }

        int charStart = getCharacterStart(charIdx);
        // A character can be drawn as several glyphs. A hit on any but the first one is never at its leading edge.
        boolean leading = (hit.isLeading() && charIdx == charStart);
        int charEnd = getCharacterEnd(charIdx);
        
        if ( ! leading && getLineCount() > 1) {
            // If this is a wrapped paragraph and hit character is at end of hit line, make sure that the
            // "character hit" stays at the end of the hit line (and not at the beginning of the next line).
            leading = (getLineOfCharacter(charIdx) + 1 < getLineCount() && charEnd >= textLayout().getTextLine( line, false ).end());
            if (leading) charIdx = charStart;
        }

        if(x < lineBounds.getMinX() || x > lineBounds.getMaxX()) {
            if(leading) {
                return CharacterHit.insertionAt(charIdx);
            } else {
                return CharacterHit.insertionAt(charEnd);
            }
        } else {
            if(leading) {
                return CharacterHit.leadingHalfOf(charIdx);
            } else {
                return CharacterHit.trailingHalfOf(charIdx, charEnd);
            }
        }
    }

}
