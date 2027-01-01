package org.fxmisc.richtext;

import static org.reactfx.EventStreams.*;
import static org.reactfx.util.Tuples.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.beans.NamedArg;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableSet;
import javafx.collections.transformation.FilteredList;
import javafx.css.CssMetaData;
import javafx.css.PseudoClass;
import javafx.css.StyleConverter;
import javafx.css.Styleable;
import javafx.css.StyleableObjectProperty;
import javafx.event.Event;
import javafx.event.EventHandler;
import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.IndexRange;
import javafx.scene.input.InputMethodEvent;
import javafx.scene.input.InputMethodRequests;
import javafx.scene.input.InputMethodTextRun;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import javafx.scene.text.TextFlow;

import org.fxmisc.flowless.Cell;
import org.fxmisc.flowless.VirtualFlow;
import org.fxmisc.flowless.VirtualFlowHit;
import org.fxmisc.flowless.Virtualized;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.model.Codec;
import org.fxmisc.richtext.model.EditableStyledDocument;
import org.fxmisc.richtext.model.GenericEditableStyledDocument;
import org.fxmisc.richtext.model.Paragraph;
import org.fxmisc.richtext.model.ReadOnlyStyledDocument;
import org.fxmisc.richtext.model.PlainTextChange;
import org.fxmisc.richtext.model.Replacement;
import org.fxmisc.richtext.model.RichTextChange;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyledDocument;
import org.fxmisc.richtext.model.StyledSegment;
import org.fxmisc.richtext.model.TextOps;
import org.fxmisc.richtext.model.TwoDimensional;
import org.fxmisc.richtext.model.TwoLevelNavigator;
import org.fxmisc.richtext.event.MouseOverTextEvent;
import org.fxmisc.richtext.util.SubscribeableContentsObsSet;
import org.fxmisc.richtext.util.UndoUtils;
import org.fxmisc.undo.UndoManager;
import org.reactfx.EventStream;
import org.reactfx.EventStreams;
import org.reactfx.Guard;
import org.reactfx.Subscription;
import org.reactfx.Suspendable;
import org.reactfx.SuspendableEventStream;
import org.reactfx.SuspendableNo;
import org.reactfx.collection.LiveList;
import org.reactfx.collection.SuspendableList;
import org.reactfx.util.Tuple2;
import org.reactfx.value.Val;
import org.reactfx.value.Var;

/**
 * Text editing control that renders and edits a {@link EditableStyledDocument}.
 *
 * Accepts user input (keyboard, mouse) and provides API to assign style to text ranges. It is suitable for
 * syntax highlighting and rich-text editors.
 *
 * <h3>Adding Scrollbars to the Area</h3>
 *
 * <p>By default, scroll bars do not appear when the content spans outside of the viewport.
 * To add scroll bars, the area needs to be wrapped in a {@link VirtualizedScrollPane}. For example, </p>
 * <pre><code>
 * // shows area without scroll bars
 * InlineCssTextArea area = new InlineCssTextArea();
 *
 * // add scroll bars that will display as needed
 * VirtualizedScrollPane&lt;InlineCssTextArea&gt; vsPane = new VirtualizedScrollPane&lt;&gt;(area);
 *
 * Parent parent = // creation code
 * parent.getChildren().add(vsPane)
 * </code></pre>
 *
 * <h3>Auto-Scrolling to the Caret</h3>
 *
 * <p>Every time the underlying {@link EditableStyledDocument} changes via user interaction (e.g. typing) through
 * the {@code GenericStyledArea}, the area will scroll to insure the caret is kept in view. However, this does not
 * occur if changes are done programmatically. For example, let's say the area is displaying the bottom part
 * of the area's {@link EditableStyledDocument} and some code changes something in the top part of the document
 * that is not currently visible. If there is no call to {@link #requestFollowCaret()} at the end of that code,
 * the area will not auto-scroll to that section of the document. The change will occur, and the user will continue
 * to see the bottom part of the document as before. If such a call is there, then the area will scroll
 * to the top of the document and no longer display the bottom part of it.</p>
 * <p>For example...</p>
 * <pre><code>
 * // assuming the user is currently seeing the top of the area
 *
 * // then changing the bottom, currently not visible part of the area...
 * int startParIdx = 40;
 * int startColPosition = 2;
 * int endParIdx = 42;
 * int endColPosition = 10;
 *
 * // ...by itself will not scroll the viewport to where the change occurs
 * area.replaceText(startParIdx, startColPosition, endParIdx, endColPosition, "replacement text");
 *
 * // adding this line after the last modification to the area will cause the viewport to scroll to that change
 * // leaving the following line out will leave the viewport unaffected and the user will not notice any difference
 * area.requestFollowCaret();
 * </code></pre>
 *
 * <p>Additionally, when overriding the default user-interaction behavior, remember to include a call
 * to {@link #requestFollowCaret()}.</p>
 *
 * <h3>Setting the area's {@link UndoManager}</h3>
 *
 * <p>
 *     The default UndoManager can undo/redo either {@link PlainTextChange}s or {@link RichTextChange}s. To create
 *     your own specialized version that may use changes different than these (or a combination of these changes
 *     with others), create them using the convenient factory methods in {@link UndoUtils}.
 * </p>
 *
 * <h3>Overriding default keyboard behavior</h3>
 *
 * {@code GenericStyledArea} uses {@link javafx.scene.input.KeyEvent#KEY_TYPED KEY_TYPED} to handle ordinary
 * character input and {@link javafx.scene.input.KeyEvent#KEY_PRESSED KEY_PRESSED} to handle control key
 * combinations (including Enter and Tab). To add or override some keyboard
 * shortcuts, while keeping the rest in place, you would combine the default
 * event handler with a new one that adds or overrides some of the default
 * key combinations.
 * <p>
 *     For example, this is how to bind {@code Ctrl+S} to the {@code save()} operation:
 * </p>
 * <pre><code>
 * import static javafx.scene.input.KeyCode.*;
 * import static javafx.scene.input.KeyCombination.*;
 * import static org.fxmisc.wellbehaved.event.EventPattern.*;
 * import static org.fxmisc.wellbehaved.event.InputMap.*;
 *
 * import org.fxmisc.wellbehaved.event.Nodes;
 *
 * // installs the following consume InputMap,
 * // so that a CTRL+S event saves the document and consumes the event
 * Nodes.addInputMap(area, consume(keyPressed(S, CONTROL_DOWN), event -&gt; save()));
 * </code></pre>
 *
 * <h3>Overriding default mouse behavior</h3>
 *
 * The area's default mouse behavior properly handles auto-scrolling and dragging the selected text to a new location.
 * As such, some parts cannot be partially overridden without it affecting other behavior.
 *
 * <p>The following lists either {@link org.fxmisc.wellbehaved.event.EventPattern}s that cannot be
 * overridden without negatively affecting the default mouse behavior or describe how to safely override things
 * in a special way without disrupting the auto scroll behavior.</p>
 * <ul>
 *     <li>
 *         <em>First (1 click count) Primary Button Mouse Pressed Events:</em>
 *         (<code>EventPattern.mousePressed(MouseButton.PRIMARY).onlyIf(e -&gt; e.getClickCount() == 1)</code>).
 *         Do not override. Instead, use {@link #onOutsideSelectionMousePressed},
 *         {@link #onInsideSelectionMousePressReleased}, or see next item.
 *     </li>
 *     <li>(
 *         <em>All Other Mouse Pressed Events (e.g., Primary with 2+ click count):</em>
 *         Aside from hiding the context menu if it is showing (use {@link #hideContextMenu()} some((where in your
 *         overriding InputMap to maintain this behavior), these can be safely overridden via any of the
 *         {@link org.fxmisc.wellbehaved.event.template.InputMapTemplate InputMapTemplate's factory methods} or
 *         {@link org.fxmisc.wellbehaved.event.InputMap InputMap's factory methods}.
 *     </li>
 *     <li>
 *         <em>Primary-Button-only Mouse Drag Detection Events:</em>
 *         (<code>EventPattern.eventType(MouseEvent.DRAG_DETECTED).onlyIf(e -&gt; e.getButton() == MouseButton.PRIMARY &amp;&amp; !e.isMiddleButtonDown() &amp;&amp; !e.isSecondaryButtonDown())</code>).
 *         Do not override. Instead, use {@link #onNewSelectionDrag} or {@link #onSelectionDrag}.
 *     </li>
 *     <li>
 *         <em>Primary-Button-only Mouse Drag Events:</em>
 *         (<code>EventPattern.mouseDragged().onlyIf(e -&gt; e.getButton() == MouseButton.PRIMARY &amp;&amp; !e.isMiddleButtonDown() &amp;&amp; !e.isSecondaryButtonDown())</code>)
 *         Do not override, but see next item.
 *     </li>
 *     <li>
 *         <em>All Other Mouse Drag Events:</em>
 *         You may safely override other Mouse Drag Events using different
 *         {@link org.fxmisc.wellbehaved.event.EventPattern}s without affecting default behavior only if
 *         process InputMaps (
 *         {@link org.fxmisc.wellbehaved.event.template.InputMapTemplate#process(javafx.event.EventType, BiFunction)},
 *         {@link org.fxmisc.wellbehaved.event.template.InputMapTemplate#process(org.fxmisc.wellbehaved.event.EventPattern, BiFunction)},
 *         {@link org.fxmisc.wellbehaved.event.InputMap#process(javafx.event.EventType, Function)}, or
 *         {@link org.fxmisc.wellbehaved.event.InputMap#process(org.fxmisc.wellbehaved.event.EventPattern, Function)}
 *         ) are used and {@link org.fxmisc.wellbehaved.event.InputHandler.Result#PROCEED} is returned.
 *         The area has a "catch all" Mouse Drag InputMap that will auto scroll towards the mouse drag event when it
 *         occurs outside the bounds of the area and will stop auto scrolling when the mouse event occurs within the
 *         area. However, this only works if the event is not consumed before the event reaches that InputMap.
 *         To insure the auto scroll feature is enabled, set {@link #isAutoScrollOnDragDesired()} to true in your
 *         process InputMap. If the feature is not desired for that specific drag event, set it to false in the
 *         process InputMap.
 *         <em>Note: Due to this "catch-all" nature, all Mouse Drag Events are consumed.</em>
 *     </li>
 *     <li>
 *         <em>Primary-Button-only Mouse Released Events:</em>
 *         (<code>EventPattern.mouseReleased().onlyIf(e -&gt; e.getButton() == MouseButton.PRIMARY &amp;&amp; !e.isMiddleButtonDown() &amp;&amp; !e.isSecondaryButtonDown())</code>).
 *         Do not override. Instead, use {@link #onNewSelectionDragFinished}, {@link #onSelectionDropped}, or see next item.
 *     </li>
 *     <li>
 *         <em>All other Mouse Released Events:</em>
 *         You may override other Mouse Released Events using different
 *         {@link org.fxmisc.wellbehaved.event.EventPattern}s without affecting default behavior only if
 *         process InputMaps (
 *         {@link org.fxmisc.wellbehaved.event.template.InputMapTemplate#process(javafx.event.EventType, BiFunction)},
 *         {@link org.fxmisc.wellbehaved.event.template.InputMapTemplate#process(org.fxmisc.wellbehaved.event.EventPattern, BiFunction)},
 *         {@link org.fxmisc.wellbehaved.event.InputMap#process(javafx.event.EventType, Function)}, or
 *         {@link org.fxmisc.wellbehaved.event.InputMap#process(org.fxmisc.wellbehaved.event.EventPattern, Function)}
 *         ) are used and {@link org.fxmisc.wellbehaved.event.InputHandler.Result#PROCEED} is returned.
 *         The area has a "catch-all" InputMap that will consume all mouse released events and stop auto scroll if it
 *         was scrolling. However, this only works if the event is not consumed before the event reaches that InputMap.
 *         <em>Note: Due to this "catch-all" nature, all Mouse Released Events are consumed.</em>
 *     </li>
 * </ul>
 *
 * <h3>CSS, Style Classes, and Pseudo Classes</h3>
 * <p>
 *     Refer to the <a href="https://github.com/FXMisc/RichTextFX/wiki/RichTextFX-CSS-Reference-Guide">
 *         RichTextFX CSS Reference Guide
 *     </a>.
 * </p>
 *
 * <h3>Area Actions and Other Operations</h3>
 * <p>
 *     To distinguish the actual operations one can do on this area from the boilerplate methods
 *     within this area (e.g. properties and their getters/setters, etc.), look at the interfaces
 *     this area implements. Each lists and documents methods that fall under that category.
 * </p>
 * <p>
 *     To update multiple portions of the area's underlying document in one call, see {@link #createMultiChange()}.
 * </p>
 *
 * <h3>Calculating a Position Within the Area</h3>
 * <p>
 *     To calculate a position or index within the area, read through the javadoc of
 *     {@link org.fxmisc.richtext.model.TwoDimensional} and {@link org.fxmisc.richtext.model.TwoDimensional.Bias}.
 *     Also, read the difference between "position" and "index" in
 *     {@link org.fxmisc.richtext.model.StyledDocument#getAbsolutePosition(int, int)}.
 * </p>
 *
 * @see EditableStyledDocument
 * @see TwoDimensional
 * @see org.fxmisc.richtext.model.TwoDimensional.Bias
 * @see VirtualFlow
 * @see VirtualizedScrollPane
 * @see Caret
 * @see Selection
 * @see CaretSelectionBind
 *
 * @param <PS> type of style that can be applied to paragraphs (e.g. {@link TextFlow}.
 * @param <SEG> type of segment used in {@link Paragraph}. Can be only text (plain or styled) or
 *             a type that combines text and other {@link Node}s.
 * @param <S> type of style that can be applied to a segment.
 */
public class GenericStyledArea<PS, SEG, S> extends Region
        implements
        TextEditingArea<PS, SEG, S>,
        EditActions<PS, SEG, S>,
        ClipboardActions<PS, SEG, S>,
        NavigationActions<PS, SEG, S>,
        StyleActions<PS, S>,
        UndoActions,
        ViewActions<PS, SEG, S>,
        TwoDimensional,
        Virtualized {

    /**
     * Index range [0, 0).
     */
    public static final IndexRange EMPTY_RANGE = new IndexRange(0, 0);

    private static final PseudoClass READ_ONLY = PseudoClass.getPseudoClass("readonly");
    private static final PseudoClass HAS_CARET = PseudoClass.getPseudoClass("has-caret");
    private static final PseudoClass FIRST_PAR = PseudoClass.getPseudoClass("first-paragraph");
    private static final PseudoClass LAST_PAR  = PseudoClass.getPseudoClass("last-paragraph");

    /* ********************************************************************** *
     *                                                                        *
     * Properties                                                             *
     *                                                                        *
     * Properties affect behavior and/or appearance of this control.          *
     *                                                                        *
     * They are readable and writable by the client code and never change by  *
     * other means, i.e. they contain either the default value or the value   *
     * set by the client code.                                                *
     *                                                                        *
     * ********************************************************************** */

    /**
     * Text color for highlighted text.
     */
    private final StyleableObjectProperty<Paint> highlightTextFill
            = new CustomStyleableProperty<>(Color.WHITE, "highlightTextFill", this, HIGHLIGHT_TEXT_FILL);

    // editable property
    private final BooleanProperty editable = new SimpleBooleanProperty(this, "editable", true) {
        @Override
        protected void invalidated() {
            ((Region) getBean()).pseudoClassStateChanged(READ_ONLY, !get());
        }
    };
    @Override public final BooleanProperty editableProperty() { return editable; }
    // Don't remove as FXMLLoader doesn't recognise default methods !
    @Override public void setEditable(boolean value) { editable.set(value); }
    @Override public boolean isEditable() { return editable.get(); }

    private final ReadOnlyBooleanProperty overwriteMode;
    /**
     * Indicates weather the area is in overwrite or insert mode.
     */
    public final ReadOnlyBooleanProperty overwriteModeProperty() { return overwriteMode; }
    public boolean isOverwriteMode() { return overwriteMode.get(); }

    // wrapText property
    private final BooleanProperty wrapText = new SimpleBooleanProperty(this, "wrapText");
    @Override public final BooleanProperty wrapTextProperty() { return wrapText; }
    // Don't remove as FXMLLoader doesn't recognise default methods !
    @Override public void setWrapText(boolean value) { wrapText.set(value); }
    @Override public boolean isWrapText() { return wrapText.get(); }

    // undo manager
    private UndoManager undoManager;
    @Override public UndoManager getUndoManager() { return undoManager; }
    /**
     * @param undoManager may be null in which case a no op undo manager will be set.
     */
    @Override public void setUndoManager(UndoManager undoManager) {
        this.undoManager.close();
        this.undoManager = undoManager != null ? undoManager : UndoUtils.noOpUndoManager();
    }

    private Locale textLocale = Locale.getDefault();
    /**
     * This is used to determine word and sentence breaks while navigating or selecting.
     * Override this method if your paragraph or text style accommodates Locales as well.
     * @return Locale.getDefault() by default
     */
    @Override
    public Locale getLocale() { return textLocale; }
    public void setLocale( Locale editorLocale ) {
        textLocale = editorLocale;
    }

    private final ObjectProperty<Duration> mouseOverTextDelay = new SimpleObjectProperty<>(null);
    @Override public ObjectProperty<Duration> mouseOverTextDelayProperty() { return mouseOverTextDelay; }

    private final ObjectProperty<IntFunction<? extends Node>> paragraphGraphicFactory = new SimpleObjectProperty<>(null);
    @Override public ObjectProperty<IntFunction<? extends Node>> paragraphGraphicFactoryProperty() { return paragraphGraphicFactory; }

    /**
     * Recreates the given paragraph graphic by index if it is visible.
     * @param allParagraphIndex All paragraph index of the paragraph whose graphic is to be recreated.
     */
    public void recreateParagraphGraphic( int allParagraphIndex ) {
        ObjectProperty<IntFunction<? extends Node>> gProp;
        Optional<Cell<Paragraph<PS, SEG, S>, ParagraphBox<PS, SEG, S>>> opt = getCellIfVisible(allParagraphIndex);
        if (opt.isEmpty()) return;
        gProp = opt.get().getNode().graphicFactoryProperty();
        gProp.unbind();
        gProp.bind(paragraphGraphicFactoryProperty());
    }

    /**
     * @param allParagraphIndex All paragraph index of the paragraph whose graphic is to be returned.
     * @return The graphic {@code Node} of the paragraph at the given all paragraph index,
     *         or {@code null} if the paragraph is not visible.
     */
    public Node getParagraphGraphic( int allParagraphIndex ) {
        return getCellIfVisible(allParagraphIndex)
                .map(c -> c.getNode().getGraphic())
                .orElse(null);
    }

    /**
     * This Node is shown to the user, centered over the area, when the area has no text content.
     * <br>To customize the placeholder's layout override {@link #configurePlaceholder( Node )}
     */
    public final void setPlaceholder(Node value) { setPlaceholder(value,Pos.CENTER); }
    public void setPlaceholder(Node value, Pos where) { placeHolderProp.set(value); placeHolderPos = Objects.requireNonNull(where); }
    private ObjectProperty<Node> placeHolderProp = new SimpleObjectProperty<>(this, "placeHolder", null);
    public final ObjectProperty<Node> placeholderProperty() { return placeHolderProp; }
    public final Node getPlaceholder() { return placeHolderProp.get(); }
    private Pos placeHolderPos = Pos.CENTER;

    private ObjectProperty<ContextMenu> contextMenu = new SimpleObjectProperty<>(null);
    @Override public final ObjectProperty<ContextMenu> contextMenuObjectProperty() { return contextMenu; }
    // Don't remove as FXMLLoader doesn't recognise default methods !
    @Override public void setContextMenu(ContextMenu menu) { contextMenu.set(menu); }
    @Override public ContextMenu getContextMenu() { return contextMenu.get(); }

    protected final boolean isContextMenuPresent() { return contextMenu.get() != null; }

    private DoubleProperty contextMenuXOffset = new SimpleDoubleProperty(2);
    @Override public final DoubleProperty contextMenuXOffsetProperty() { return contextMenuXOffset; }
    // Don't remove as FXMLLoader doesn't recognise default methods !
    @Override public void setContextMenuXOffset(double offset) { contextMenuXOffset.set(offset); }
    @Override public double getContextMenuXOffset() { return contextMenuXOffset.get(); }

    private DoubleProperty contextMenuYOffset = new SimpleDoubleProperty(2);
    @Override public final DoubleProperty contextMenuYOffsetProperty() { return contextMenuYOffset; }
    // Don't remove as FXMLLoader doesn't recognise default methods !
    @Override public void setContextMenuYOffset(double offset) { contextMenuYOffset.set(offset); }
    @Override public double getContextMenuYOffset() { return contextMenuYOffset.get(); }

    private final BooleanProperty useInitialStyleForInsertion = new SimpleBooleanProperty();
    @Override public BooleanProperty useInitialStyleForInsertionProperty() { return useInitialStyleForInsertion; }

    private Optional<Tuple2<Codec<PS>, Codec<StyledSegment<SEG, S>>>> styleCodecs = Optional.empty();
    @Override public void setStyleCodecs(Codec<PS> paragraphStyleCodec, Codec<StyledSegment<SEG, S>> styledSegCodec) {
        styleCodecs = Optional.of(t(paragraphStyleCodec, styledSegCodec));
    }
    @Override public Optional<Tuple2<Codec<PS>, Codec<StyledSegment<SEG, S>>>> getStyleCodecs() {
        return styleCodecs;
    }

    @Override public Var<Double> estimatedScrollXProperty() { return virtualFlow.estimatedScrollXProperty(); }

    @Override public Var<Double> estimatedScrollYProperty() { return virtualFlow.estimatedScrollYProperty(); }

    private final SubscribeableContentsObsSet<CaretNode> caretSet;
    private final SubscribeableContentsObsSet<Selection<PS, SEG, S>> selectionSet;

    public final boolean addCaret(CaretNode caret) {
        if (caret.getArea() != this) {
            throw new IllegalArgumentException(String.format(
                    "The caret (%s) is associated with a different area (%s), " +
                            "not this area (%s)", caret, caret.getArea(), this));
        }
        return caretSet.add(caret);
    }

    public final boolean removeCaret(CaretNode caret) {
        if (caret != caretSelectionBind.getUnderlyingCaret() && caretSet.remove(caret)) {
            getCellIfVisible(caret.getParagraphIndex()).ifPresent(
                c -> c.getNode().caretsProperty().remove(caret)
            );
            caret.dispose();
            return true;
        } else {
            return false;
        }
    }

    public final boolean addSelection(Selection<PS, SEG, S> selection) {
        if (selection.getArea() != this) {
            throw new IllegalArgumentException(String.format(
                    "The selection (%s) is associated with a different area (%s), " +
                            "not this area (%s)", selection, selection.getArea(), this));
        }
        return selectionSet.add(selection);
    }

    public final boolean removeSelection(Selection<PS, SEG, S> selection) {
        if (selection != caretSelectionBind.getUnderlyingSelection() && selectionSet.remove(selection)) {
            for (int p = selection.getStartParagraphIndex(); p <= selection.getEndParagraphIndex(); p++) {
                getCellIfVisible(p).ifPresent(c -> c.getNode().selectionsProperty().remove(selection));
            }
            selection.dispose();
            return true;
        } else {
            return false;
        }
    }

    /* ********************************************************************** *
     *                                                                        *
     * Mouse Behavior Hooks                                                   *
     *                                                                        *
     * Hooks for overriding some of the default mouse behavior                *
     *                                                                        *
     * ********************************************************************** */

    @Override public final EventHandler<MouseEvent> getOnOutsideSelectionMousePressed() { return onOutsideSelectionMousePressed.get(); }
    @Override public final void setOnOutsideSelectionMousePressed(EventHandler<MouseEvent> handler) { onOutsideSelectionMousePressed.set( handler ); }
    @Override public final ObjectProperty<EventHandler<MouseEvent>> onOutsideSelectionMousePressedProperty() { return onOutsideSelectionMousePressed; }
    private final ObjectProperty<EventHandler<MouseEvent>> onOutsideSelectionMousePressed = new SimpleObjectProperty<>( e -> {
        moveTo( hit( e.getX(), e.getY() ).getInsertionIndex(), SelectionPolicy.CLEAR );
    });

    @Override public final EventHandler<MouseEvent> getOnInsideSelectionMousePressReleased() { return onInsideSelectionMousePressReleased.get(); }
    @Override public final void setOnInsideSelectionMousePressReleased(EventHandler<MouseEvent> handler) { onInsideSelectionMousePressReleased.set( handler ); }
    @Override public final ObjectProperty<EventHandler<MouseEvent>> onInsideSelectionMousePressReleasedProperty() { return onInsideSelectionMousePressReleased; }
    private final ObjectProperty<EventHandler<MouseEvent>> onInsideSelectionMousePressReleased = new SimpleObjectProperty<>( e -> {
        moveTo( hit( e.getX(), e.getY() ).getInsertionIndex(), SelectionPolicy.CLEAR );
    });

    private final ObjectProperty<Consumer<Point2D>> onNewSelectionDrag = new SimpleObjectProperty<>(p -> {
        CharacterHit hit = hit(p.getX(), p.getY());
        moveTo(hit.getInsertionIndex(), SelectionPolicy.ADJUST);
    });
    @Override public final ObjectProperty<Consumer<Point2D>> onNewSelectionDragProperty() { return onNewSelectionDrag; }

    @Override public final EventHandler<MouseEvent> getOnNewSelectionDragFinished() { return onNewSelectionDragFinished.get(); }
    @Override public final void setOnNewSelectionDragFinished(EventHandler<MouseEvent> handler) { onNewSelectionDragFinished.set( handler ); }
    @Override public final ObjectProperty<EventHandler<MouseEvent>> onNewSelectionDragFinishedProperty() { return onNewSelectionDragFinished; }
    private final ObjectProperty<EventHandler<MouseEvent>> onNewSelectionDragFinished = new SimpleObjectProperty<>( e -> {
        CharacterHit hit = hit(e.getX(), e.getY());
        moveTo(hit.getInsertionIndex(), SelectionPolicy.ADJUST);
    });

    private final ObjectProperty<Consumer<Point2D>> onSelectionDrag = new SimpleObjectProperty<>(p -> {
        CharacterHit hit = hit(p.getX(), p.getY());
        displaceCaret(hit.getInsertionIndex());
    });
    @Override public final ObjectProperty<Consumer<Point2D>> onSelectionDragProperty() { return onSelectionDrag; }

    @Override public final EventHandler<MouseEvent> getOnSelectionDropped() { return onSelectionDropped.get(); }
    @Override public final void setOnSelectionDropped(EventHandler<MouseEvent> handler) { onSelectionDropped.set( handler ); }
    @Override public final ObjectProperty<EventHandler<MouseEvent>> onSelectionDroppedProperty() { return onSelectionDropped; }
    private final ObjectProperty<EventHandler<MouseEvent>> onSelectionDropped = new SimpleObjectProperty<>( e -> {
        moveSelectedText( hit( e.getX(), e.getY() ).getInsertionIndex() );
    });

    // not a hook, but still plays a part in the default mouse behavior
    private final BooleanProperty autoScrollOnDragDesired = new SimpleBooleanProperty(true);
    @Override public final BooleanProperty autoScrollOnDragDesiredProperty() { return autoScrollOnDragDesired; }
    // Don't remove as FXMLLoader doesn't recognise default methods !
    @Override public void setAutoScrollOnDragDesired(boolean val) { autoScrollOnDragDesired.set(val); }
    @Override public boolean isAutoScrollOnDragDesired() { return autoScrollOnDragDesired.get(); }

    /* ********************************************************************** *
     *                                                                        *
     * Observables                                                            *
     *                                                                        *
     * Observables are "dynamic" (i.e. changing) characteristics of this      *
     * control. They are not directly settable by the client code, but change *
     * in response to user input and/or API actions.                          *
     *                                                                        *
     * ********************************************************************** */

    // text
    @Override public final ObservableValue<String> textProperty() { return content.textProperty(); }

    // rich text
    @Override public final StyledDocument<PS, SEG, S> getDocument() { return content; }

    private CaretSelectionBind<PS, SEG, S> caretSelectionBind;
    @Override public final CaretSelectionBind<PS, SEG, S> getCaretSelectionBind() { return caretSelectionBind; }

    // length
    @Override public final ObservableValue<Integer> lengthProperty() { return content.lengthProperty(); }

    // paragraphs
    @Override public LiveList<Paragraph<PS, SEG, S>> getParagraphs() { return content.getParagraphs(); }

    private final SuspendableList<Paragraph<PS, SEG, S>> visibleParagraphs;
    @Override public final LiveList<Paragraph<PS, SEG, S>> getVisibleParagraphs() { return visibleParagraphs; }

    // beingUpdated
    private final SuspendableNo beingUpdated = new SuspendableNo();
    @Override public final SuspendableNo beingUpdatedProperty() { return beingUpdated; }

    // total width estimate
    @Override public Val<Double> totalWidthEstimateProperty() { return virtualFlow.totalWidthEstimateProperty(); }

    // total height estimate
    @Override public Val<Double> totalHeightEstimateProperty() { return virtualFlow.totalHeightEstimateProperty(); }

    /* ********************************************************************** *
     *                                                                        *
     * Event streams                                                          *
     *                                                                        *
     * ********************************************************************** */

    @Override public EventStream<List<RichTextChange<PS, SEG, S>>> multiRichChanges() { return content.multiRichChanges(); }

    @Override public EventStream<List<PlainTextChange>> multiPlainChanges() { return content.multiPlainChanges(); }

    // text changes
    @Override public final EventStream<PlainTextChange> plainTextChanges() { return content.plainChanges(); }

    // rich text changes
    @Override public final EventStream<RichTextChange<PS, SEG, S>> richChanges() { return content.richChanges(); }

    private final SuspendableEventStream<?> viewportDirty;
    @Override public final EventStream<?> viewportDirtyEvents() { return viewportDirty; }

    /* ********************************************************************** *
     *                                                                        *
     * Private fields                                                         *
     *                                                                        *
     * ********************************************************************** */

    private Subscription subscriptions = () -> {};

    private final VirtualFlow<Paragraph<PS, SEG, S>, Cell<Paragraph<PS, SEG, S>, ParagraphBox<PS, SEG, S>>> virtualFlow;

    // the document contains all paragraphs (including folded ones).
    // however, the virtual flow does not need to display those, so keeping filtered
    // reduces the work flowless has to do when walking items for viewport filling during layouts.
    private final FilteredList<Paragraph<PS, SEG, S>> virtualFlowParagraphs;
    private final Predicate<PS> foldStyleCheck;

    // used for two-level navigation, where on the higher level are
    // paragraphs and on the lower level are lines within a paragraph
    private final TwoLevelNavigator paragraphLineNavigator;

    private boolean paging, followCaretRequested = false;

    /* ********************************************************************** *
     *                                                                        *
     * Fields necessary for Cloning                                           *
     *                                                                        *
     * ********************************************************************** */

    private final EditableStyledDocument<PS, SEG, S> content;
    @Override public final EditableStyledDocument<PS, SEG, S> getContent() { return content; }

    private final S initialTextStyle;
    @Override public final S getInitialTextStyle() { return initialTextStyle; }

    private final PS initialParagraphStyle;
    @Override public final PS getInitialParagraphStyle() { return initialParagraphStyle; }

    private final BiConsumer<TextFlow, PS> applyParagraphStyle;
    @Override public final BiConsumer<TextFlow, PS> getApplyParagraphStyle() { return applyParagraphStyle; }

    // TODO: Currently, only undo/redo respect this flag.
    private final boolean preserveStyle;
    @Override public final boolean isPreserveStyle() { return preserveStyle; }

    /* ********************************************************************** *
     *                                                                        *
     * Miscellaneous                                                          *
     *                                                                        *
     * ********************************************************************** */

    private final TextOps<SEG, S> segmentOps;
    @Override public final TextOps<SEG, S> getSegOps() { return segmentOps; }

    private final EventStream<Boolean> autoCaretBlinksSteam;
    final EventStream<Boolean> autoCaretBlink() { return autoCaretBlinksSteam; }

    /* ********************************************************************** *
     *                                                                        *
     * Constructors                                                           *
     *                                                                        *
     * ********************************************************************** */

    /**
     * Creates a text area with empty text content.
     *
     * @param initialParagraphStyle style to use in places where no other style is
     * specified (yet).
     * @param applyParagraphStyle function that, given a {@link TextFlow} node and
     * a style, applies the style to the paragraph node. This function is
     * used by the default skin to apply style to paragraph nodes.
     * @param initialTextStyle style to use in places where no other style is
     * specified (yet).
     * @param segmentOps The operations which are defined on the text segment objects.
     * @param nodeFactory A function which is used to create the JavaFX scene nodes for a
     *        particular segment.
     */
    public GenericStyledArea(@NamedArg("initialParagraphStyle") PS initialParagraphStyle,
                             @NamedArg("applyParagraphStyle")   BiConsumer<TextFlow, PS> applyParagraphStyle,
                             @NamedArg("initialTextStyle")      S initialTextStyle,
                             @NamedArg("segmentOps")            TextOps<SEG, S> segmentOps,
                             @NamedArg("nodeFactory")           Function<StyledSegment<SEG, S>, Node> nodeFactory) {
        this(initialParagraphStyle, applyParagraphStyle, initialTextStyle, segmentOps, true, nodeFactory);
    }

    /**
     * Same as {@link #GenericStyledArea(Object, BiConsumer, Object, TextOps, Function)} but also allows one
     * to specify whether the undo manager should be a plain or rich undo manager via {@code preserveStyle}.
     *
     * @param initialParagraphStyle style to use in places where no other style is specified (yet).
     * @param applyParagraphStyle function that, given a {@link TextFlow} node and
     *                            a style, applies the style to the paragraph node. This function is
     *                            used by the default skin to apply style to paragraph nodes.
     * @param initialTextStyle style to use in places where no other style is specified (yet).
     * @param segmentOps The operations which are defined on the text segment objects.
     * @param preserveStyle whether to use an undo manager that can undo/redo {@link RichTextChange}s or
     *                      {@link PlainTextChange}s
     * @param nodeFactory A function which is used to create the JavaFX scene node for a particular segment.
     */
    public GenericStyledArea(@NamedArg("initialParagraphStyle") PS initialParagraphStyle,
                             @NamedArg("applyParagraphStyle")   BiConsumer<TextFlow, PS> applyParagraphStyle,
                             @NamedArg("initialTextStyle")      S initialTextStyle,
                             @NamedArg("segmentOps")            TextOps<SEG, S> segmentOps,
                             @NamedArg("preserveStyle")         boolean preserveStyle,
                             @NamedArg("nodeFactory")           Function<StyledSegment<SEG, S>, Node> nodeFactory) {
        this(initialParagraphStyle, applyParagraphStyle, initialTextStyle,
                new GenericEditableStyledDocument<>(initialParagraphStyle, initialTextStyle, segmentOps), segmentOps, preserveStyle, nodeFactory);
    }

    /**
     * The same as {@link #GenericStyledArea(Object, BiConsumer, Object, TextOps, Function)} except that
     * this constructor can be used to create another {@code GenericStyledArea} that renders and edits the same
     * {@link EditableStyledDocument} or when one wants to use a custom {@link EditableStyledDocument} implementation.
     */
    public GenericStyledArea(
            @NamedArg("initialParagraphStyle") PS initialParagraphStyle,
            @NamedArg("applyParagraphStyle")   BiConsumer<TextFlow, PS> applyParagraphStyle,
            @NamedArg("initialTextStyle")      S initialTextStyle,
            @NamedArg("document")              EditableStyledDocument<PS, SEG, S> document,
            @NamedArg("segmentOps")            TextOps<SEG, S> segmentOps,
            @NamedArg("nodeFactory")           Function<StyledSegment<SEG, S>, Node> nodeFactory) {
        this(initialParagraphStyle, applyParagraphStyle, initialTextStyle, document, segmentOps, true, nodeFactory);

    }

    /**
     * Creates an area with flexibility in all of its options.
     *
     * @param initialParagraphStyle style to use in places where no other style is specified (yet).
     * @param applyParagraphStyle function that, given a {@link TextFlow} node and
     *                            a style, applies the style to the paragraph node. This function is
     *                            used by the default skin to apply style to paragraph nodes.
     * @param initialTextStyle style to use in places where no other style is specified (yet).
     * @param document the document to render and edit
     * @param segmentOps The operations which are defined on the text segment objects.
     * @param preserveStyle whether to use an undo manager that can undo/redo {@link RichTextChange}s or
     *                      {@link PlainTextChange}s
     * @param nodeFactory A function which is used to create the JavaFX scene node for a particular segment.
     */
    public GenericStyledArea(
            @NamedArg("initialParagraphStyle") PS initialParagraphStyle,
            @NamedArg("applyParagraphStyle")   BiConsumer<TextFlow, PS> applyParagraphStyle,
            @NamedArg("initialTextStyle")      S initialTextStyle,
            @NamedArg("document")              EditableStyledDocument<PS, SEG, S> document,
            @NamedArg("segmentOps")            TextOps<SEG, S> segmentOps,
            @NamedArg("preserveStyle")         boolean preserveStyle,
            @NamedArg("nodeFactory")           Function<StyledSegment<SEG, S>, Node> nodeFactory) {
        this.initialTextStyle = initialTextStyle;
        this.initialParagraphStyle = initialParagraphStyle;
        this.preserveStyle = preserveStyle;
        this.content = document;
        this.applyParagraphStyle = applyParagraphStyle;
        this.segmentOps = segmentOps;

        undoManager = UndoUtils.defaultUndoManager(this);

        // allow tab traversal into area
        setFocusTraversable(true);

        this.setBackground(new Background(new BackgroundFill(Color.WHITE, CornerRadii.EMPTY, Insets.EMPTY)));
        getStyleClass().add("styled-text-area");
        getStylesheets().add(StyledTextArea.class.getResource("styled-text-area.css").toExternalForm());

        // keeps track of currently used non-empty cells
        @SuppressWarnings("unchecked")
        ObservableSet<ParagraphBox<PS, SEG, S>> nonEmptyCells = FXCollections.observableSet();

        caretSet = new SubscribeableContentsObsSet<>();
        manageSubscription(() -> {
            List<CaretNode> l = new ArrayList<>(caretSet);
            caretSet.clear();
            l.forEach(CaretNode::dispose);
        });

        selectionSet = new SubscribeableContentsObsSet<>();
        manageSubscription(() -> {
            List<Selection<PS, SEG, S>> l = new ArrayList<>(selectionSet);
            selectionSet.clear();
            l.forEach(Selection::dispose);
        });

        // Initialize content
        foldStyleCheck = getFoldStyleCheck();
        virtualFlowParagraphs = new FilteredList<>(
                getParagraphs(),
                paragraph -> !foldStyleCheck.test(paragraph.getParagraphStyle())
        );

        virtualFlow = VirtualFlow.createVertical(
                virtualFlowParagraphs,
                par -> {
                    Cell<Paragraph<PS, SEG, S>, ParagraphBox<PS, SEG, S>> cell = createCell(
                            par,
                            applyParagraphStyle,
                            nodeFactory);
                    nonEmptyCells.add(cell.getNode());
                    return cell.beforeReset(() -> nonEmptyCells.remove(cell.getNode()))
                            .afterUpdateItem(p -> nonEmptyCells.add(cell.getNode()));
                });
        getChildren().add(virtualFlow);

        // initialize navigator
        IntSupplier cellCount = () -> getParagraphs().size();
        IntUnaryOperator cellLength = i -> getParagraphLinesCount(i);
        paragraphLineNavigator = new TwoLevelNavigator(cellCount, cellLength);

        viewportDirty = merge(
                // no need to check for width & height invalidations as scroll values update when these do

                // scale
                invalidationsOf(scaleXProperty()),
                invalidationsOf(scaleYProperty()),

                // scroll
                invalidationsOf(estimatedScrollXProperty()),
                invalidationsOf(estimatedScrollYProperty())
        ).suppressible();

        autoCaretBlinksSteam = EventStreams.valuesOf(focusedProperty()
                .and(editableProperty())
                .and(disabledProperty().not())
        );

        caretSelectionBind = new CaretSelectionBindImpl<>("main-caret", "main-selection",this);
        caretSelectionBind.paragraphIndexProperty().addListener( this::skipOverFoldedParagraphs );
        caretSet.add(caretSelectionBind.getUnderlyingCaret());
        selectionSet.add(caretSelectionBind.getUnderlyingSelection());

        visibleParagraphs = LiveList.map(virtualFlow.visibleCells(), c -> c.getNode().getParagraph()).suspendable();

        final Suspendable omniSuspendable = Suspendable.combine(
                beingUpdated, // must be first, to be the last one to release

                visibleParagraphs
        );
        manageSubscription(omniSuspendable.suspendWhen(content.beingUpdatedProperty()));

        // dispatch MouseOverTextEvents when mouseOverTextDelay is not null
        EventStreams.valuesOf(mouseOverTextDelayProperty())
                .flatMap(delay -> delay != null
                        ? mouseOverTextEvents(nonEmptyCells, delay)
                        : EventStreams.never())
                .subscribe(evt -> Event.fireEvent(this, evt));

        this.overwriteMode = new GenericStyledAreaBehavior(this).overwriteModeProperty();

        // Setup place holder visibility & placement
        final Val<Boolean> showPlaceholder = Val.create
        (
            () -> getLength() == 0 && ! isFocused(),
            lengthProperty(), focusedProperty()
        );

        placeHolderProp.addListener( (ob,ov,newNode) -> displayPlaceHolder( showPlaceholder.getValue(), newNode ) );
        showPlaceholder.addListener( (ob,ov,show) -> displayPlaceHolder( show, getPlaceholder() ) );

        if ( Platform.isFxApplicationThread() ) initInputMethodHandling();
        else Platform.runLater( () -> initInputMethodHandling() );
    }

    private void initInputMethodHandling()
    {
        if( Platform.isSupported( ConditionalFeature.INPUT_METHOD ) )
        {
            setOnInputMethodTextChanged( event -> handleInputMethodEvent(event) );
            // Both of these have to be set for input composition to work !
            setInputMethodRequests( new InputMethodRequests()
            {
                @Override public Point2D getTextLocation( int offset ) {
                    return getCaretBounds()
                   	    .or( () -> getCharacterBoundsOnScreen( offset, offset ) )
                   	    .map( cb -> new Point2D( cb.getMaxX() - 5, cb.getMaxY() ) )
                   	    .orElseGet( () -> new Point2D( 10,10 ) );
                }

                @Override public int getLocationOffset( int x, int y ) {
                    return 0;
                }

                @Override public void cancelLatestCommittedText() {}

                @Override public String getSelectedText() {
                    return GenericStyledArea.this.getSelectedText();
                }
            });
        }
    }

    // Start/Length of the text under input method composition
    private int imstart;
    private int imlength;

    protected void handleInputMethodEvent( InputMethodEvent event )
    {
        if ( isEditable() && !isDisabled() )
        {
            // remove previous input method text (if any) or selected text
            if ( imlength != 0 ) {
                selectRange( imstart, imstart + imlength );
            }

            // Insert committed text
            if ( event.getCommitted().length() != 0 ) {
                replaceText( getSelection(), event.getCommitted() );
            }

            // Replace composed text
            imstart = getSelection().getStart();
            StringBuilder composed = new StringBuilder();

            for ( InputMethodTextRun run : event.getComposed() ) {
                composed.append( run.getText() );
            }

            replaceText( getSelection(), composed.toString() );
            imlength = composed.length();

            if ( imlength != 0 )
            {
                int pos = imstart;
                for ( InputMethodTextRun run : event.getComposed() ) {
                    int endPos = pos + run.getText().length();
                    pos = endPos;
                }

                // Set caret position in composed text
                int caretPos = event.getCaretPosition();
                if ( caretPos >= 0 && caretPos < imlength ) {
                    selectRange( imstart + caretPos, imstart + caretPos );
                }
            }
        }
    }

    private Node placeholder;
    private boolean positionPlaceholder = false;

    private void displayPlaceHolder( boolean show, Node newNode )
    {
        if ( placeholder != null && (! show || newNode != placeholder) )
        {
            placeholder.layoutXProperty().unbind();
            placeholder.layoutYProperty().unbind();
            getChildren().remove( placeholder );
            placeholder = null;
            setClip( null );
        }
        if ( newNode != null && show && newNode != placeholder )
        {
            configurePlaceholder( newNode );
            getChildren().add( newNode );
            placeholder = newNode;
        }
    }

    /**
     * Override this to customize the placeholder's layout.
     * <br>The default position is centered over the area.
     */
    protected void configurePlaceholder( Node placeholder )
    {
        positionPlaceholder = true;
    }

    /* ********************************************************************** *
     *                                                                        *
     * Queries                                                                *
     *                                                                        *
     * Queries are parameterized observables.                                 *
     *                                                                        *
     * ********************************************************************** */

    @Override
    public final double getViewportHeight() {
        return virtualFlow.getHeight();
    }

    @Override
    public final Optional<Integer> allParToVisibleParIndex(int allParIndex) {
        if (allParIndex < 0 || allParIndex >= getParagraphs().size()) {
            return Optional.empty();
        }
        
        int virtualIndex = virtualFlowParagraphs.getViewIndex( allParIndex );
        
        if ( virtualIndex >= 0 )
        {
            // the first and last visible index are those of the last layout, so bring them up to date with any changes
            virtualFlow.layout();
            int firstVisibleIndex = virtualFlow.getFirstVisibleIndex();
            int lastVisibleIndex = virtualFlow.getLastVisibleIndex();
            
            if ( virtualIndex >= firstVisibleIndex && virtualIndex <= lastVisibleIndex )
            {
                int visibleIndex = virtualIndex - firstVisibleIndex;
                
                if ( virtualFlow.visibleCells().get( visibleIndex ).getNode().getIndex() == allParIndex )
                {
                    return Optional.of( visibleIndex );
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public final int visibleParToAllParIndex(int visibleParIndex) {
        if (visibleParIndex < 0 || (visibleParIndex > 0 && visibleParIndex >= getVisibleParagraphs().size())) {
            throw new IllegalArgumentException("visibleParIndex is out of bounds: " + visibleParIndex);
        }

        try {
            // the first visible index is that of the last layout, so bring it up to date with any changes
            virtualFlow.layout();
            Cell<Paragraph<PS,SEG,S>, ParagraphBox<PS,SEG,S>> visibleCell = null;

            if ( visibleParIndex > 0 ) visibleCell = virtualFlow.visibleCells().get( visibleParIndex );
            else visibleCell = virtualFlow.getCellIfVisible( virtualFlow.getFirstVisibleIndex() )
                       .orElseGet( () -> virtualFlow.visibleCells().get( visibleParIndex ) );

            return visibleCell.getNode().getIndex();
        }
        catch ( IndexOutOfBoundsException | NoSuchElementException EX )
        {
            return -1;
        }
    }

    @Override
    public CharacterHit hit(double x, double y) {
        // mouse position used, so account for padding
        double adjustedX = x - getInsets().getLeft();
        double adjustedY = y - getInsets().getTop();
        VirtualFlowHit<Cell<Paragraph<PS, SEG, S>, ParagraphBox<PS, SEG, S>>> hit = virtualFlow.hit(adjustedX, adjustedY);
        if(hit.isBeforeCells()) {
            return CharacterHit.insertionAt(0);
        } else if(hit.isAfterCells()) {
            return CharacterHit.insertionAt(getLength());
        } else {
            int parIdx = virtualFlowParagraphs.getSourceIndex(hit.getCellIndex());
            int parOffset = getParagraphOffset(parIdx);
            ParagraphBox<PS, SEG, S> cell = hit.getCell().getNode();
            Point2D cellOffset = hit.getCellOffset();
            CharacterHit parHit = cell.hit(cellOffset);
            return parHit.offset(parOffset);
        }
    }

    @Override
    public final int lineIndex(int paragraphIndex, int columnPosition) {
        return getCellIfVisible(paragraphIndex)
                .map(c -> c.getNode().getCurrentLineIndex(columnPosition))
                .orElse(0);
    }

    @Override
    public int getParagraphLinesCount(int paragraphIndex) {
        return isParagraphHidden(paragraphIndex) ? 0 : getCell(paragraphIndex).getLineCount();
    }

    @Override
    public Optional<Bounds> getCharacterBoundsOnScreen(int from, int to) {
        if (from < 0) {
            throw new IllegalArgumentException("From is negative: " + from);
        }
        if (from > to) {
            throw new IllegalArgumentException(String.format("From is greater than to. from=%s to=%s", from, to));
        }
        if (to > getLength()) {
            throw new IllegalArgumentException(String.format("To is greater than area's length. length=%s, to=%s", getLength(), to));
        }

        if (from == to) {
            int parIdx = offsetToPosition( from, Bias.Forward ).getMajor();
            if ( isParagraphHidden( parIdx ) ) return Optional.empty();

            CaretNode cursor = new CaretNode( "", this, from );
            ParagraphBox<?,?,?> paragrafBox = getCell( parIdx );
            paragrafBox.caretsProperty().add( cursor );
            Bounds cursorBounds = paragrafBox.getCaretBoundsOnScreen( cursor );
            paragrafBox.caretsProperty().remove( cursor );

            if ( cursorBounds != null && ! cursorBounds.isEmpty() )
            {
                Bounds emptyCharBounds = new BoundingBox(
                    cursorBounds.getMinX()+1, cursorBounds.getMinY()+1,
                    cursorBounds.getWidth()-1, cursorBounds.getHeight()-2
                );
                return Optional.of( emptyCharBounds );
            }
            return Optional.empty();
        }

        // no bounds exist if range is just a newline character
        if (getText(from, to).equals("\n")) {
            return Optional.empty();
        }

        // if 'from' is the newline character at the end of a multi-line paragraph, it returns a Bounds that whose
        //  minX & minY are the minX and minY of the paragraph itself, not the newline character. So, ignore it.
        int realFrom = getText(from, from + 1).equals("\n") ? from + 1 : from;

        Position startPosition = offsetToPosition(realFrom, Bias.Forward);
        int startRow = startPosition.getMajor();
        Position endPosition = startPosition.offsetBy(to - realFrom, Bias.Forward);
        int endRow = endPosition.getMajor();
        if (startRow == endRow) {
            return getRangeBoundsOnScreen(startRow, startPosition.getMinor(), endPosition.getMinor());
        } else {
            Optional<Bounds> rangeBounds = getRangeBoundsOnScreen(startRow, startPosition.getMinor(),
                    getParagraph(startRow).length());
            for (int i = startRow + 1; i <= endRow; i++) {
                Optional<Bounds> nextLineBounds = getRangeBoundsOnScreen(i, 0,
                        i == endRow
                                ? endPosition.getMinor()
                                : getParagraph(i).length()
                );
                if (nextLineBounds.isPresent()) {
                    if (rangeBounds.isPresent()) {
                        Bounds lineBounds = nextLineBounds.get();
                        rangeBounds = rangeBounds.map(b -> {
                            double minX = Math.min(b.getMinX(),   lineBounds.getMinX());
                            double minY = Math.min(b.getMinY(),   lineBounds.getMinY());
                            double maxX = Math.max(b.getMaxX(),   lineBounds.getMaxX());
                            double maxY = Math.max(b.getMaxY(),   lineBounds.getMaxY());
                            return new BoundingBox(minX, minY, maxX - minX, maxY - minY);
                        });
                    } else {
                        rangeBounds = nextLineBounds;
                    }
                }
            }
            return rangeBounds;
        }
    }

    @Override
    public final String getText(int start, int end) {
        return content.getText(start, end);
    }

    @Override
    public String getText(int paragraph) {
        return content.getText(paragraph);
    }

    @Override
    public String getText(IndexRange range) {
        return content.getText(range);
    }

    @Override
    public StyledDocument<PS, SEG, S> subDocument(int start, int end) {
        return content.subSequence(start, end);
    }

    @Override
    public StyledDocument<PS, SEG, S> subDocument(int paragraphIndex) {
        return content.subDocument(paragraphIndex);
    }

    @Override
    public IndexRange getParagraphSelection(Selection selection, int paragraph) {
        int startPar = selection.getStartParagraphIndex();
        int endPar = selection.getEndParagraphIndex();

        if(selection.getLength() == 0 || paragraph < startPar || paragraph > endPar) {
            return EMPTY_RANGE;
        }

        int start = paragraph == startPar ? selection.getStartColumnPosition() : 0;
        int end = paragraph == endPar ? selection.getEndColumnPosition() : getParagraphLength(paragraph) + 1;

        // force rangeProperty() to be valid
        selection.getRange();

        return new IndexRange(start, end);
    }

    @Override
    public S getStyleOfChar(int index) {
        return content.getStyleOfChar(index);
    }

    @Override
    public S getStyleAtPosition(int position) {
        return content.getStyleAtPosition(position);
    }

    @Override
    public IndexRange getStyleRangeAtPosition(int position) {
        return content.getStyleRangeAtPosition(position);
    }

    @Override
    public StyleSpans<S> getStyleSpans(int from, int to) {
        return content.getStyleSpans(from, to);
    }

    @Override
    public S getStyleOfChar(int paragraph, int index) {
        return content.getStyleOfChar(paragraph, index);
    }

    @Override
    public S getStyleAtPosition(int paragraph, int position) {
        return content.getStyleAtPosition(paragraph, position);
    }

    @Override
    public IndexRange getStyleRangeAtPosition(int paragraph, int position) {
        return content.getStyleRangeAtPosition(paragraph, position);
    }

    @Override
    public StyleSpans<S> getStyleSpans(int paragraph) {
        return content.getStyleSpans(paragraph);
    }

    @Override
    public StyleSpans<S> getStyleSpans(int paragraph, int from, int to) {
        return content.getStyleSpans(paragraph, from, to);
    }

    @Override
    public int getAbsolutePosition(int paragraphIndex, int columnIndex) {
        return content.getAbsolutePosition(paragraphIndex, columnIndex);
    }

    @Override
    public Position position(int row, int col) {
        return content.position(row, col);
    }

    @Override
    public Position offsetToPosition(int charOffset, Bias bias) {
        return content.offsetToPosition(charOffset, bias);
    }

    @Override
    public Bounds getVisibleParagraphBoundsOnScreen(int visibleParagraphIndex) {
        return getParagraphBoundsOnScreen(virtualFlow.visibleCells().get(visibleParagraphIndex));
    }

    @Override
    public Optional<Bounds> getParagraphBoundsOnScreen(int paragraphIndex) {
        return getCellIfVisible(paragraphIndex).map(this::getParagraphBoundsOnScreen);
    }

    @Override
    public final <T extends Node & Caret> Optional<Bounds> getCaretBoundsOnScreen(T caret) {
        Optional<Bounds> caretBounds;
        try { // This is the default mechanism, but sometimes throws just like in followCaret()
            caretBounds = getCellIfVisible(caret.getParagraphIndex())
                    .map(c -> c.getNode().getCaretBoundsOnScreen(caret));
        }
        catch ( IllegalArgumentException EX ) {
            // This is an alternative mechanism, to address https://github.com/FXMisc/RichTextFX/issues/1048
            caretBounds = Optional.ofNullable( caretSelectionBind.getUnderlyingCaret().getLayoutBounds() );
        }
        return caretBounds;
    }


    /* ********************************************************************** *
     *                                                                        *
     * Actions                                                                *
     *                                                                        *
     * Actions change the state of this control. They typically cause a       *
     * change of one or more observables and/or produce an event.             *
     *                                                                        *
     * ********************************************************************** */

    @Override
    public void scrollXToPixel(double pixel) {
        suspendVisibleParsWhile(() -> virtualFlow.scrollXToPixel(pixel));
    }

    @Override
    public void scrollYToPixel(double pixel) {
        suspendVisibleParsWhile(() -> virtualFlow.scrollYToPixel(pixel));
    }

    @Override
    public void scrollXBy(double deltaX) {
        suspendVisibleParsWhile(() -> virtualFlow.scrollXBy(deltaX));
    }

    @Override
    public void scrollYBy(double deltaY) {
        suspendVisibleParsWhile(() -> virtualFlow.scrollYBy(deltaY));
    }

    @Override
    public void scrollBy(Point2D deltas) {
        suspendVisibleParsWhile(() -> virtualFlow.scrollBy(deltas));
    }

    @Override
    public void showParagraphInViewport(int paragraphIndex) {
        suspendVisibleParsWhile(() -> forVisibleParagraphIndex(paragraphIndex, virtualFlow::show));
    }

    @Override
    public void showParagraphAtTop(int paragraphIndex) {
        suspendVisibleParsWhile(() -> forVisibleParagraphIndex(paragraphIndex, virtualFlow::showAsFirst));
    }

    @Override
    public void showParagraphAtBottom(int paragraphIndex) {
        suspendVisibleParsWhile(() -> forVisibleParagraphIndex(paragraphIndex, virtualFlow::showAsLast));
    }

    @Override
    public void showParagraphRegion(int paragraphIndex, Bounds region) {
        suspendVisibleParsWhile(() -> forVisibleParagraphIndex(paragraphIndex, p -> virtualFlow.show(p, region)));
    }

    public void showParagraphAtCenter(int paragraphIndex) {
        double offset = Math.floor( getHeight() / 2.0 );
        suspendVisibleParsWhile(() -> forVisibleParagraphIndex(paragraphIndex, p -> virtualFlow.showAtOffset(p, offset)));
    }

    /**
     * @param allParagraphIndex the index of the paragraph in the underlying document.
     * @param action the action to perform on the virtual-flow index of the paragraph, if visible / not folded.
     */
    private void forVisibleParagraphIndex(int allParagraphIndex, IntConsumer action) {
        int virtualIndex = getVisibleParagraphIndexBefore(allParagraphIndex);
        if ( virtualIndex < 0 ) virtualIndex = getVisibleParagraphIndexAfter(allParagraphIndex);
        if ( virtualIndex >= 0 ) action.accept(virtualIndex);
    }

    private int getVisibleParagraphIndexBefore(int allParagraphIndex) {
        for ( int i = allParagraphIndex ; i >= 0 ; i-- ) {
            int virtualIndex = virtualFlowParagraphs.getViewIndex(i);
            if ( virtualIndex >= 0 ) return virtualIndex;
        }
        return -1;
    }

    private int getVisibleParagraphIndexAfter(int allParagraphIndex) {
        for ( int i = allParagraphIndex + 1; i < getParagraphs().size(); i++ ) {
            int virtualIndex = virtualFlowParagraphs.getViewIndex(i);
            if ( virtualIndex >= 0 ) return virtualIndex;
        }
        return -1;
    }

    @Override
    public void requestFollowCaret() {
        followCaretRequested = true;
        requestLayout();
    }

    @Override
    public void lineStart(SelectionPolicy policy) {
        moveTo(getCurrentParagraph(), getCurrentLineStartInParargraph(), policy);
    }

    @Override
    public void lineEnd(SelectionPolicy policy) {
        int paragraph = getCurrentParagraph();
        int end = getCurrentLineEndInParargraph();
        // At a soft wrap, End belongs to the preceding line even though the offset starts the next.
        // This uses the cell because lineIndex(int, int) is always 0 if the paragraph isn't visible in the viewport.
        ParagraphBox<PS, SEG, S> cell = getCell(paragraph);
        CaretNode caret = caretSelectionBind.getUnderlyingCaret();
        boolean wrapped = end < getParagraphLength(paragraph)
                && cell.getCurrentLineIndex(end) > cell.getCurrentLineIndex(caret);
        beingUpdatedProperty().suspendWhile(() -> {
            moveTo(paragraph, end, policy);
            if (wrapped) caret.setTrailingEdge(true);
        });
    }

    public int getCurrentLineStartInParargraph() {
        return getCell(getCurrentParagraph()).getCurrentLineStartPosition(caretSelectionBind.getUnderlyingCaret());
    }

    public int getCurrentLineEndInParargraph() {
        return getCell(getCurrentParagraph()).getCurrentLineEndPosition(caretSelectionBind.getUnderlyingCaret());
    }

    private double caretPrevY = -1;
    private LineSelection<PS, SEG, S> lineHighlighter;
    private ObjectProperty<Paint> lineHighlighterFill;

    /**
     * The default fill is "highlighter" yellow. It can also be styled using CSS with:<br>
     * <code>.styled-text-area .line-highlighter { -fx-fill: lime; }</code><br>
     * CSS selectors from Path, Shape, and Node can also be used.
     */
    public void setLineHighlighterFill( Paint highlight )
    {
        if ( lineHighlighterFill != null && highlight != null ) {
            lineHighlighterFill.set( highlight );
        }
        else {
            boolean lineHighlightOn = isLineHighlighterOn();
            if ( lineHighlightOn ) setLineHighlighterOn( false );

            if ( highlight == null ) lineHighlighterFill = null;
            else lineHighlighterFill = new SimpleObjectProperty( highlight );

            if ( lineHighlightOn ) setLineHighlighterOn( true );
        }
    }

    public boolean isLineHighlighterOn() {
        return lineHighlighter != null && selectionSet.contains( lineHighlighter ) ;
    }

    /**
     * Highlights the line that the main caret is on.<br>
     * Line highlighting automatically follows the caret.
     */
    public void setLineHighlighterOn( boolean show )
    {
        if ( show )
        {
            if ( lineHighlighter != null ) return;

            lineHighlighter = new LineSelection<>( this, lineHighlighterFill );

            Consumer<Bounds> caretListener = b ->
            {
                if ( lineHighlighter != null && (b.getMinY() != caretPrevY || getCaretColumn() == 1) ) {
                    if ( getSelection().getLength() != 0 ) lineHighlighter.deselect();
                    else lineHighlighter.selectCurrentLine();
                    caretPrevY = b.getMinY();
                }
            };

            caretBoundsProperty().addListener( (ob,ov,nv) -> nv.ifPresent( caretListener ) );
            getCaretBounds().ifPresent( caretListener );
            selectionProperty().addListener( (ob,ov,nv) ->
            {
                if ( lineHighlighter != null ) {
            	    if ( nv.getLength() == 0 ) lineHighlighter.selectCurrentLine();
            	    else if ( ov.getLength() == 0 ) lineHighlighter.deselect();
                }
            });
            selectionSet.add( lineHighlighter );
        }
        else if ( lineHighlighter != null ) {
            selectionSet.remove( lineHighlighter );
            lineHighlighter.deselect();
            lineHighlighter = null;
            caretPrevY = -1;
        }
    }

    /**
     * Scrolls the text one line UP while maintaining the caret's
     * position on screen, so that it is now on the NEXT line.
     * <i>Note: If the caret isn't visible then this is a noop.</i>
     */
    public void nextLine(SelectionPolicy selectionPolicy) {
        scrollLine( +1, selectionPolicy );
    }

    /**
     * Scrolls the text one line DOWN while maintaining the caret's
     * position on screen, so that it is now on the PREVIOUS line.
     * <i>Note: If the caret isn't visible then this is a noop.</i>
     */
    public void prevLine(SelectionPolicy selectionPolicy) {
        scrollLine( -1, selectionPolicy );
    }

    /**
     * Scrolls the text (direction*caretHeight) while maintaining the caret's current
     * position on screen. <i>Note: If the caret isn't visible then this is a noop.</i>
     */
    private void scrollLine(int direction, SelectionPolicy selectionPolicy) {
        getCaretBoundsOnScreen( getCaretSelectionBind().getUnderlyingCaret() )
           .map( caretBounds -> (caretBounds.getHeight()-2) * direction )
           .ifPresent( deltaY -> scrollText(deltaY, selectionPolicy) );
    }

    @Override
    public void prevPage(SelectionPolicy selectionPolicy) {
    	// Paging up and we're in the first frame then move/select to start.
        if ( firstVisibleParToAllParIndex() == 0 ) {
            caretSelectionBind.moveTo( 0, selectionPolicy );
        }
        else page( -1, selectionPolicy );
    }

    @Override
    public void nextPage(SelectionPolicy selectionPolicy) {
        // Paging down and we're in the last frame then move/select to end.
        if ( lastVisibleParToAllParIndex() == getParagraphs().size()-1 ) {
            caretSelectionBind.moveTo( getLength(), selectionPolicy );
        }
        else page( +1, selectionPolicy );
    }

    /**
     * @param pgCount the number of pages to page up/down.
     * <br>Negative numbers for paging up and positive for down.
     */
    private void page(int pgCount, SelectionPolicy selectionPolicy)
    {
    	scrollText( pgCount * getViewportHeight(), selectionPolicy );
    }

    /**
     * Scrolls the text by deltaY while maintaining the caret's current position on screen.
     */
    private void scrollText(double deltaY, SelectionPolicy selectionPolicy)
    {
        // Use underlying caret to get the same behaviour as navigating up/down a line where the x position is sticky
        Optional<Bounds> cb = caretSelectionBind.getUnderlyingCaret().getCaretBounds();

        paging = true; // Prevent scroll from reverting back to the current caret position
        suspendVisibleParsWhile( () -> virtualFlow.scrollYBy( deltaY ) );

        cb.map( this::screenToLocal ) // Place caret near the same on screen position as before
            .map( b -> hit( b.getMinX(), b.getMinY()+b.getHeight()/2.0 ).getInsertionIndex() )
            .ifPresent( i -> caretSelectionBind.moveTo( i, selectionPolicy ) );

        // Adjust scroll by a few pixels to get the caret at the exact on screen location as before
        cb.ifPresent( prev -> getCaretBounds().map( newB -> newB.getMinY() - prev.getMinY() )
            .filter( delta -> delta != 0.0 ).ifPresent( delta -> scrollYBy( delta ) ) );
    }

    @Override
    public void displaceCaret(int pos) {
        caretSelectionBind.displaceCaret(pos);
    }

    @Override
    public void setStyle(int from, int to, S style) {
        content.setStyle(from, to, style);
    }

    @Override
    public void setStyle(int paragraph, S style) {
        content.setStyle(paragraph, style);
    }

    @Override
    public void setStyle(int paragraph, int from, int to, S style) {
        content.setStyle(paragraph, from, to, style);
    }

    @Override
    public void setStyleSpans(int from, StyleSpans<? extends S> styleSpans) {
        content.setStyleSpans(from, styleSpans);
    }

    @Override
    public void setStyleSpans(int paragraph, int from, StyleSpans<? extends S> styleSpans) {
        content.setStyleSpans(paragraph, from, styleSpans);
    }

    @Override
    public void setParagraphStyle(int paragraph, PS paragraphStyle) {
        content.setParagraphStyle(paragraph, paragraphStyle);
    }

    /**
     * If you want to preset the style to be used for inserted text. Note that useInitialStyleForInsertion overrides this if true.
     */
    public final void setTextInsertionStyle( S txtStyle ) { insertionTextStyle = txtStyle; }
    public final S getTextInsertionStyle() { return insertionTextStyle; }
    private S insertionTextStyle;

    @Override
    public final S getTextStyleForInsertionAt(int pos) {
    	if ( insertionTextStyle != null ) {
        	return insertionTextStyle;
        } else if ( useInitialStyleForInsertion.get() ) {
            return initialTextStyle;
        } else {
            return content.getStyleAtPosition(pos);
        }
    }

    private PS insertionParagraphStyle;
    /**
     * If you want to preset the style to be used. Note that useInitialStyleForInsertion overrides this if true.
     */
    public final void setParagraphInsertionStyle( PS paraStyle ) { insertionParagraphStyle = paraStyle; }
    public final PS getParagraphInsertionStyle() { return insertionParagraphStyle; }

    @Override
    public final PS getParagraphStyleForInsertionAt(int pos) {
    	if ( insertionParagraphStyle != null ) {
        	return insertionParagraphStyle;
        } else if ( useInitialStyleForInsertion.get() ) {
            return initialParagraphStyle;
        } else {
            return content.getParagraphStyleAtPosition(pos);
        }
    }

    @Override
    public void replaceText(int start, int end, String text) {
        StyledDocument<PS, SEG, S> doc = ReadOnlyStyledDocument.fromString(
                text, getParagraphStyleForInsertionAt(start), getTextStyleForInsertionAt(start), segmentOps
        );
        replace(start, end, doc);
    }

    @Override
    public void replace(int start, int end, SEG seg, S style) {
        if (style == null) style = getTextStyleForInsertionAt(start);
        StyledDocument<PS, SEG, S> doc = ReadOnlyStyledDocument.fromSegment(
                seg, getParagraphStyleForInsertionAt(start), style, segmentOps
        );
        replace(start, end, doc);
    }

    @Override
    public void replace(int start, int end, StyledDocument<PS, SEG, S> replacement) {
        content.replace(start, end, replacement);

        int newCaretPos = start + replacement.length();
        selectRange(newCaretPos, newCaretPos);
    }

    void replaceMulti(List<Replacement<PS, SEG, S>> replacements) {
        content.replaceMulti(replacements);

        // don't update selection as this is not the main method through which the area is updated
        // leave that up to the developer using it to determine what to do
    }

    @Override
    public MultiChangeBuilder<PS, SEG, S> createMultiChange() {
        return new MultiChangeBuilder<>(this);
    }

    @Override
    public MultiChangeBuilder<PS, SEG, S> createMultiChange(int initialNumOfChanges) {
        return new MultiChangeBuilder<>(this, initialNumOfChanges);
    }

    /**
     * Facilitates keeping folded paragraphs out of the virtual flow,
     * so Flowless does not have to materialize and traverse zero-height cells.
     *
     * @return a Predicate that given a paragraph style, returns true if it includes folding.
     */
    protected Predicate<PS> getFoldStyleCheck() {
        // By default, no paragraph is folded. Concrete text areas that expose folding should override this method.
        return style -> false;
    }

    /**
     * Convenience method to fold (hide/collapse) the currently selected paragraphs,
     * into (i.e. excluding) the first paragraph of the range.
     *
     * @param styleMixin Given a paragraph style PS, return a <b>new</b> PS that will activate folding.
     *
     * <p>See {@link #fold(int, int, UnaryOperator)} for more info.</p>
     */
    protected void foldSelectedParagraphs( UnaryOperator<PS> styleMixin )
    {
        IndexRange range = getSelection();
        fold( range.getStart(), range.getEnd(), styleMixin );
    }

    /**
     * Folds (hides/collapses) paragraphs from <code>start</code> to <code>
     * end</code>, into (i.e. excluding) the first paragraph of the range.
     *
     * @param styleMixin Given a paragraph style PS, return a <b>new</b> PS that will activate folding.
     *
     * <p>See {@link #fold(int, int, UnaryOperator)} for more info.</p>
     */
    protected void foldParagraphs( int start, int end, UnaryOperator<PS> styleMixin )
    {
        start = getAbsolutePosition( start, 0 );
        end = getAbsolutePosition( end, getParagraphLength( end ) );
        fold( start, end, styleMixin );
    }

    /**
     * Folds (hides/collapses) paragraphs from character position <code>startPos</code>
     * to <code>endPos</code>, into (i.e. excluding) the first paragraph of the range.
     *
     * <p>Folding is achieved with the help of paragraph styling, which is applied to the paragraph's
     * TextFlow object through the applyParagraphStyle BiConsumer (supplied in the constructor to
     * GenericStyledArea). When applyParagraphStyle is to apply fold styling it just needs to set
     * the TextFlow's visibility to collapsed for it to be folded. See {@code InlineCssTextArea},
     * {@code StyleClassedTextArea}, and {@code RichTextDemo} for different ways of doing this.
     * Also read the GitHub Wiki.</p>
     *
     * <p>The UnaryOperator <code>styleMixin</code> must return a
     * different paragraph style Object to what was submitted.</p>
     *
     * @param styleMixin Given a paragraph style PS, return a <b>new</b> PS that will activate folding.
     */
    protected void fold( int startPos, int endPos, UnaryOperator<PS> styleMixin )
    {
        ReadOnlyStyledDocument<PS, SEG, S> subDoc;
        UnaryOperator<Paragraph<PS, SEG, S>> mapper;

        subDoc = (ReadOnlyStyledDocument<PS, SEG, S>) subDocument( startPos, endPos );
        mapper = p -> p.setParagraphStyle( styleMixin.apply( p.getParagraphStyle() ) );

        for ( int p = 1; p < subDoc.getParagraphCount(); p++ ) {
            subDoc = subDoc.replaceParagraph( p, mapper ).get1();
        }

        replace( startPos, endPos, subDoc );
        recreateParagraphGraphic( offsetToPosition( startPos, Bias.Backward ).getMajor() );
        moveTo( startPos );
        foldCheck = true;
    }

    protected boolean foldCheck = false;

    private void skipOverFoldedParagraphs( ObservableValue<? extends Integer> ob, Integer prevParagraph, Integer newParagraph )
    {
        if ( isParagraphFolded(newParagraph) )
        {
            // Prevent Ctrl+A and Ctrl+End breaking when the last paragraph is folded
            // github.com/FXMisc/RichTextFX/pull/965#issuecomment-706268116
            if ( newParagraph == getParagraphs().size() - 1 ) return;

            int skip = (newParagraph - prevParagraph > 0) ? +1 : -1;
            int p = newParagraph + skip;

            while ( p > 0 && p < getParagraphs().size() ) {
                if ( isParagraphFolded(p) )  p += skip;
                else break;
            }

            if ( p < 0 || p == getParagraphs().size() ) p = prevParagraph;
            int col = Math.min( getCaretColumn(), getParagraphLength( p ) );

            if ( getSelection().getLength() == 0 )  moveTo( p, col );
            else moveTo( p, col, SelectionPolicy.EXTEND );
        }
    }

    private boolean isParagraphFolded(int index) {
        return foldCheck && foldStyleCheck.test(getParagraphs().get(index).getParagraphStyle());
    }

    /**
     * Whether the paragraph is kept out of the virtual flow and so has no cell. Unlike {@link #isParagraphFolded},
     * this also holds while a fold is being made, and for a fold made through another area showing the same document.
     */
    boolean isParagraphHidden(int index) {
        return virtualFlowParagraphs.getViewIndex(index) < 0;
    }

    /**
     * Unfolds paragraphs <code>startingFrom</code> onwards for the currently folded block.
     *
     * <p>The UnaryOperator <code>styleMixin</code> must return a
     * different paragraph style Object to what was submitted.</p>
     *
     * @param isFolded Given a paragraph style PS check if it's folded.
     * @param styleMixin Given a paragraph style PS, return a <b>new</b> PS that excludes fold styling.
     */
    protected void unfoldParagraphs( int startingFrom, Predicate<PS> isFolded, UnaryOperator<PS> styleMixin )
    {
        LiveList<Paragraph<PS, SEG, S>> pList = getParagraphs();
        int to = startingFrom;

        while ( ++to < pList.size() )
        {
            if ( ! isFolded.test( pList.get( to ).getParagraphStyle() ) ) break;
        }

        if ( --to > startingFrom )
        {
            ReadOnlyStyledDocument<PS, SEG, S> subDoc;
            UnaryOperator<Paragraph<PS, SEG, S>> mapper;

            int startPos = getAbsolutePosition( startingFrom, 0 );
            int endPos = getAbsolutePosition( to, getParagraphLength( to ) );

            subDoc = (ReadOnlyStyledDocument<PS, SEG, S>) subDocument( startPos, endPos );
            mapper = p -> p.setParagraphStyle( styleMixin.apply( p.getParagraphStyle() ) );

            for ( int p = 1; p < subDoc.getParagraphCount(); p++ ) {
                subDoc = subDoc.replaceParagraph( p, mapper ).get1();
            }

            replace( startPos, endPos, subDoc );

            moveTo( startingFrom, getParagraphLength( startingFrom ) );
            recreateParagraphGraphic( startingFrom );
        }
        
        foldCheck = (getParagraphs().size() != virtualFlowParagraphs.size());
    }

    /* ********************************************************************** *
     *                                                                        *
     * Public API                                                             *
     *                                                                        *
     * ********************************************************************** */

    @Override
    public void dispose() {
        if (undoManager != null) {
            undoManager.close();
        }
        subscriptions.unsubscribe();
        virtualFlow.dispose();
    }

    /* ********************************************************************** *
     *                                                                        *
     * Layout                                                                 *
     *                                                                        *
     * ********************************************************************** */

    private BooleanProperty autoHeightProp = new SimpleBooleanProperty();

    public BooleanProperty autoHeightProperty() {
        return autoHeightProp;
    }
    public void setAutoHeight( boolean value ) {
        autoHeightProp.set( value );
    }
    public boolean isAutoHeight() {
        return autoHeightProp.get();
    }

    @Override
    protected double computePrefHeight( double width )
    {
        if ( autoHeightProp.get() )
        {
            double height = 0.0;
            Insets in = getInsets();

            double calcWidth = getWidth();
            if ( calcWidth <= 0.0 ) calcWidth = getPrefWidth();

            for ( int p = 0; p < getParagraphs().size(); p++ ) {
                if ( ! isParagraphHidden(p) ) {
                    height += getCell( p ).computePrefHeight( calcWidth );
                }
            }
            if ( height > 0.0 ) {
                return height + in.getTop() + in.getBottom();
            }
        }
        return super.computePrefHeight( width );
    }

    @Override
    protected void layoutChildren() {
        Insets ins = getInsets();
        visibleParagraphs.suspendWhile(() -> {
            virtualFlow.resizeRelocate(
                    ins.getLeft(), ins.getTop(),
                    getWidth() - ins.getLeft() - ins.getRight(),
                    getHeight() - ins.getTop() - ins.getBottom());

            if(followCaretRequested && ! paging) {
                try (Guard g = viewportDirty.suspend()) {
                    followCaret();
                }
            }
            followCaretRequested = false;
            paging = false;
        });

        Node holder = placeholder;
        if (holder != null && holder.isManaged()) {
            if (holder.isResizable()) holder.autosize();
            if (positionPlaceholder) Region.positionInArea
            (
                holder, 0, 0, getWidth(), getHeight(), getBaselineOffset(),
                ins, placeHolderPos.getHpos(), placeHolderPos.getVpos(), isSnapToPixel()
            );
        }
    }

    /* ********************************************************************** *
     *                                                                        *
     * Package-Private methods                                                *
     *                                                                        *
     * ********************************************************************** */

    /**
     * Returns the current line as a two-level index.
     * The major number is the paragraph index, the minor
     * number is the line number within the paragraph.
     *
     * <p>This method has a side-effect of bringing the current
     * paragraph to the viewport if it is not already visible.
     */
    TwoDimensional.Position currentLine() {
        int parIdx = getCurrentParagraph();
        ParagraphBox<PS, SEG, S> cell = getCell(parIdx);
        int lineIdx = cell.getCurrentLineIndex(caretSelectionBind.getUnderlyingCaret());
        return paragraphLineNavigator.position(parIdx, lineIdx);
    }

    void showCaretAtBottom() {
        int parIdx = getCurrentParagraph();
        ParagraphBox<PS, SEG, S> cell = getCell(parIdx);
        Bounds caretBounds = cell.getCaretBounds(caretSelectionBind.getUnderlyingCaret());
        double y = caretBounds.getMaxY();
        suspendVisibleParsWhile(() -> forVisibleParagraphIndex(parIdx, p -> virtualFlow.showAtOffset(p, getViewportHeight() - y)));
    }

    void showCaretAtTop() {
        int parIdx = getCurrentParagraph();
        ParagraphBox<PS, SEG, S> cell = getCell(parIdx);
        Bounds caretBounds = cell.getCaretBounds(caretSelectionBind.getUnderlyingCaret());
        double y = caretBounds.getMinY();
        suspendVisibleParsWhile(() -> forVisibleParagraphIndex(parIdx, p -> virtualFlow.showAtOffset(p, -y)));
    }

    /**
     * Returns x coordinate of the caret in the current paragraph.
     */
    final ParagraphBox.CaretOffsetX getCaretOffsetX(CaretNode caret) {
        return getCell(caret.getParagraphIndex()).getCaretOffsetX(caret);
    }

    CharacterHit hit(ParagraphBox.CaretOffsetX x, TwoDimensional.Position targetLine) {
        int parIdx = targetLine.getMajor();
        ParagraphBox<PS, SEG, S> cell = getCell(parIdx);
        CharacterHit parHit = cell.hitTextLine(x, targetLine.getMinor());
        return parHit.offset(getParagraphOffset(parIdx));
    }

    CharacterHit hit(ParagraphBox.CaretOffsetX x, double y) {
        // don't account for padding here since height of virtualFlow is used, not area + potential padding
        VirtualFlowHit<Cell<Paragraph<PS, SEG, S>, ParagraphBox<PS, SEG, S>>> hit = virtualFlow.hit(0.0, y);
        if(hit.isBeforeCells()) {
            return CharacterHit.insertionAt(0);
        } else if(hit.isAfterCells()) {
            return CharacterHit.insertionAt(getLength());
        } else {
            int parIdx = virtualFlowParagraphs.getSourceIndex(hit.getCellIndex());
            int parOffset = getParagraphOffset(parIdx);
            ParagraphBox<PS, SEG, S> cell = hit.getCell().getNode();
            Point2D cellOffset = hit.getCellOffset();
            CharacterHit parHit = cell.hitText(x, cellOffset.getY());
            return parHit.offset(parOffset);
        }
    }

    final Optional<Bounds> getSelectionBoundsOnScreen(Selection<PS, SEG, S> selection) {
        if (selection.getLength() == 0) {
            return Optional.empty();
        }

        List<Bounds> bounds = new ArrayList<>(selection.getParagraphSpan());
        for (int i = selection.getStartParagraphIndex(); i <= selection.getEndParagraphIndex(); i++) {
            getCellIfVisible(i)
                    .ifPresent(c -> c.getNode()
                            .getSelectionBoundsOnScreen(selection)
                            .ifPresent(bounds::add)
                    );
        }

        if(bounds.size() == 0) {
            return Optional.empty();
        }
        double minX = bounds.stream().mapToDouble(Bounds::getMinX).min().getAsDouble();
        double maxX = bounds.stream().mapToDouble(Bounds::getMaxX).max().getAsDouble();
        double minY = bounds.stream().mapToDouble(Bounds::getMinY).min().getAsDouble();
        double maxY = bounds.stream().mapToDouble(Bounds::getMaxY).max().getAsDouble();
        return Optional.of(new BoundingBox(minX, minY, maxX-minX, maxY-minY));
    }

    void clearTargetCaretOffset() {
        caretSelectionBind.clearTargetOffset();
    }

    ParagraphBox.CaretOffsetX getTargetCaretOffset() {
        return caretSelectionBind.getTargetOffset();
    }

    /* ********************************************************************** *
     *                                                                        *
     * Private methods                                                        *
     *                                                                        *
     * ********************************************************************** */

    private Cell<Paragraph<PS, SEG, S>, ParagraphBox<PS, SEG, S>> createCell(
            Paragraph<PS, SEG, S> paragraph,
            BiConsumer<TextFlow, PS> applyParagraphStyle,
            Function<StyledSegment<SEG, S>, Node> nodeFactory) {

        ParagraphBox<PS, SEG, S> box = new ParagraphBox<>(paragraph, applyParagraphStyle, nodeFactory);

        box.highlightTextFillProperty().bind(highlightTextFill);
        box.wrapTextProperty().bind(wrapTextProperty());
        box.graphicFactoryProperty().bind(paragraphGraphicFactoryProperty());
        box.graphicOffset.bind(virtualFlow.breadthOffsetProperty());

        EventStream<Integer> boxIndexValues = box.indexProperty().values().filter(i -> i != -1);

        Subscription firstParPseudoClass = boxIndexValues.subscribe(idx -> box.pseudoClassStateChanged(FIRST_PAR, idx == 0));
        Subscription lastParPseudoClass = EventStreams.combine(
                boxIndexValues,
                getParagraphs().sizeProperty().values()
        ).subscribe(in -> in.exec((i, n) -> box.pseudoClassStateChanged(LAST_PAR, i == n-1)));

        // set up caret
        Function<CaretNode, Subscription> subscribeToCaret = caret -> {
            EventStream<Integer> caretIndexStream = EventStreams.nonNullValuesOf(caret.paragraphIndexProperty());

            // a new event stream needs to be created for each caret added, so that it will immediately
            // fire the box's current index value as an event, thereby running the code in the subscribe block
            // Reusing boxIndexValues will not fire its most recent event, leading to a caret not being added
            // Thus, we'll call the new event stream "fresh" box index values
            EventStream<Integer> freshBoxIndexValues = box.indexProperty().values().filter(i -> i != -1);

            return EventStreams.combine(caretIndexStream, freshBoxIndexValues)
                    .subscribe(t -> {
                        int caretParagraphIndex = t.get1();
                        int boxIndex = t.get2();
                        if (caretParagraphIndex == boxIndex) {
                            box.caretsProperty().add(caret);
                        } else {
                            box.caretsProperty().remove(caret);
                        }
                    });
        };
        Subscription caretSubscription = caretSet.addSubscriber(subscribeToCaret);

        // TODO: how should 'hasCaret' be handled now?
        Subscription hasCaretPseudoClass = EventStreams
                .combine(boxIndexValues, Val.wrap(currentParagraphProperty()).values())
                // box index (t1) == caret paragraph index (t2)
                .map(t -> t.get1().equals(t.get2()))
                .subscribe(value -> box.pseudoClassStateChanged(HAS_CARET, value));

        Function<Selection<PS, SEG, S>, Subscription> subscribeToSelection = selection -> {
            EventStream<Integer> startParagraphValues = EventStreams.nonNullValuesOf(selection.startParagraphIndexProperty());
            EventStream<Integer> endParagraphValues = EventStreams.nonNullValuesOf(selection.endParagraphIndexProperty());

            // see comment in caret section about why a new box index EventStream is needed
            EventStream<Integer> freshBoxIndexValues = box.indexProperty().values().filter(i -> i != -1);
            return EventStreams.combine(startParagraphValues, endParagraphValues, freshBoxIndexValues)
                    .subscribe(t -> {
                        int startPar = t.get1();
                        int endPar = t.get2();
                        int boxIndex = t.get3();
                        if (startPar <= boxIndex && boxIndex <= endPar) {
                            //   So that we don't add multiple paths for the same selection,
                            //   which leads to not removing the additional paths when selection is removed,
                            // this is a `Map#putIfAbsent(Key, Value)` implementation that creates the path lazily
                            SelectionPath p = box.selectionsProperty().get(selection);
                            if (p == null) {
                                // create & configure path
                                Val<IndexRange> range = Val.create(
                                        () -> box.getIndex() != -1
                                                ? getParagraphSelection(selection, box.getIndex())
                                                : EMPTY_RANGE,
                                        selection.rangeProperty()
                                );
                                SelectionPath path = new SelectionPath(range);
                                path.getStyleClass().add( selection.getSelectionName() );
                                selection.configureSelectionPath(path);

                                box.selectionsProperty().put(selection, path);
                            }
                        } else {
                            box.selectionsProperty().remove(selection);
                        }
                    });
        };
        Subscription selectionSubscription = selectionSet.addSubscriber(subscribeToSelection);

        return new Cell<Paragraph<PS, SEG, S>, ParagraphBox<PS, SEG, S>>() {

            /** The index of this cell in {@link #virtualFlowParagraphs}, or -1 if it has not been set yet. */
            private int viewIndex = -1;

            // Adding or removing folded paragraphs shifts the source index of the paragraphs below them, but not their
            // index in virtualFlowParagraphs, so the virtual flow doesn't call updateIndex for that. This relies on
            // virtualFlowParagraphs, which started observing the paragraphs before any cell did, being up to date here.
            private final Subscription sourceIndexSubscription = getParagraphs().observeChanges(ch -> updateBoxIndex());

            private void updateBoxIndex() {
                if (viewIndex >= 0 && viewIndex < virtualFlowParagraphs.size()) {
                    box.setIndex(virtualFlowParagraphs.getSourceIndex(viewIndex));
                }
            }

            @Override
            public ParagraphBox<PS, SEG, S> getNode() {
                return box;
            }

            @Override
            public void updateIndex(int index) {
                viewIndex = index;
                box.setIndex(virtualFlowParagraphs.getSourceIndex(index));
            }

            @Override
            public void dispose() {
                box.highlightTextFillProperty().unbind();
                box.wrapTextProperty().unbind();
                box.graphicFactoryProperty().unbind();
                box.graphicOffset.unbind();
                box.dispose();

                sourceIndexSubscription.unsubscribe();

                firstParPseudoClass.unsubscribe();
                lastParPseudoClass.unsubscribe();

                caretSubscription.unsubscribe();
                hasCaretPseudoClass.unsubscribe();

                selectionSubscription.unsubscribe();
            }
        };
    }

    /** Assumes this method is called within a {@link #suspendVisibleParsWhile(Runnable)} block */
    private void followCaret() {
        int parIdx = getCurrentParagraph();
        if ( isParagraphHidden( parIdx ) ) return;
        ParagraphBox<PS, SEG, S> paragrafBox = getCell( parIdx );

        Bounds caretBounds;
        try {
            // This is the default mechanism, but is also needed for https://github.com/FXMisc/RichTextFX/issues/1017
            caretBounds = paragrafBox.getCaretBounds( caretSelectionBind.getUnderlyingCaret() );
        }
        catch ( IllegalArgumentException EX ) {
            // This is an alternative mechanism, to address https://github.com/FXMisc/RichTextFX/issues/939
            caretBounds = caretSelectionBind.getUnderlyingCaret().getLayoutBounds();
        }

        double graphicWidth = paragrafBox.getGraphicPrefWidth();
        Bounds region = extendLeft(caretBounds, graphicWidth);
        double scrollX = virtualFlow.getEstimatedScrollX();

        // Ordinarily when a caret ends a selection in the target paragraph and scrolling left is required to follow
        // the caret then the selection won't be visible. So here we check for this scenario and adjust if needed.
        if ( ! isWrapText() && scrollX > 0.0 && getParagraphSelection( parIdx ).getLength() > 0 )
        {
            CaretNode selectionStart = new CaretNode( "", this, getSelection().getStart() );
            paragrafBox.caretsProperty().add( selectionStart );
            Bounds startBounds = paragrafBox.getCaretBounds( selectionStart );
            paragrafBox.caretsProperty().remove( selectionStart );

            if ( startBounds.getMinX() - graphicWidth < scrollX ) {
                region = extendLeft( startBounds, graphicWidth );
            }
        }

        // Addresses https://github.com/FXMisc/RichTextFX/issues/937#issuecomment-674319602
        if ( parIdx == getParagraphs().size()-1 && paragrafBox.getLineCount() == 1 )
        {
            region = new BoundingBox // Correcting the region's height
            (
                region.getMinX(), region.getMinY(), region.getWidth(),
                paragrafBox.getLayoutBounds().getHeight()
            );
        }

        virtualFlow.show(getVirtualParagraphIndex(parIdx), region);
    }

    private int getVirtualParagraphIndex(int allParagraphIndex) {
        int virtualIndex = virtualFlowParagraphs.getViewIndex(allParagraphIndex);
        if ( virtualIndex < 0 ) {
            throw new IllegalArgumentException("Paragraph " + allParagraphIndex + " is folded");
        }
        return virtualIndex;
    }

    private Optional<Cell<Paragraph<PS, SEG, S>, ParagraphBox<PS, SEG, S>>> getCellIfVisible(int allParagraphIndex) {
        int virtualIndex = virtualFlowParagraphs.getViewIndex(allParagraphIndex);
        return virtualIndex < 0
                ? Optional.empty()
                : virtualFlow.getCellIfVisible(virtualIndex);
    }

    private ParagraphBox<PS, SEG, S> getCell(int index) {
        return virtualFlow.getCell(getVirtualParagraphIndex(index)).getNode();
    }

    private EventStream<MouseOverTextEvent> mouseOverTextEvents(ObservableSet<ParagraphBox<PS, SEG, S>> cells, Duration delay) {
        return merge(cells, c -> c.stationaryIndices(delay).map(e -> e.unify(
                l -> l.map((pos, charIdx) -> MouseOverTextEvent.beginAt(c.localToScreen(pos), getParagraphOffset(c.getIndex()) + charIdx)),
                r -> MouseOverTextEvent.end())));
    }

    private int getParagraphOffset(int parIdx) {
        return position(parIdx, 0).toOffset();
    }

    private Bounds getParagraphBoundsOnScreen(Cell<Paragraph<PS, SEG, S>, ParagraphBox<PS, SEG, S>> cell) {
        Bounds nodeLocal = cell.getNode().getBoundsInLocal();
        Bounds nodeScreen = cell.getNode().localToScreen(nodeLocal);
        Bounds areaScreen = localToScreen(getBoundsInLocal());
        return new ScreenBounds(areaScreen).getParagraphBoundsFrom(nodeScreen);
    }

    private Optional<Bounds> getRangeBoundsOnScreen(int paragraphIndex, int from, int to) {
        return getCellIfVisible(paragraphIndex)
                .map(c -> c.getNode().getRangeBoundsOnScreen(from, to));
    }

    private void manageSubscription(Subscription subscription) {
        subscriptions = subscriptions.and(subscription);
    }

    private static Bounds extendLeft(Bounds b, double w) {
        if(w == 0) {
            return b;
        } else {
            return new BoundingBox(
                    b.getMinX() - w, b.getMinY(),
                    b.getWidth() + w, b.getHeight());
        }
    }

    private void suspendVisibleParsWhile(Runnable runnable) {
        Suspendable.combine(beingUpdated, visibleParagraphs).suspendWhile(runnable);
    }

    /* ********************************************************************** *
     *                                                                        *
     * CSS                                                                    *
     *                                                                        *
     * ********************************************************************** */

    private static final CssMetaData<GenericStyledArea<?, ?, ?>, Paint> HIGHLIGHT_TEXT_FILL = new CustomCssMetaData<>(
            "-fx-highlight-text-fill", StyleConverter.getPaintConverter(), Color.WHITE, s -> s.highlightTextFill
    );

    private static final List<CssMetaData<? extends Styleable, ?>> CSS_META_DATA_LIST;

    static {
        List<CssMetaData<? extends Styleable, ?>> styleables = new ArrayList<>(Region.getClassCssMetaData());

        styleables.add(HIGHLIGHT_TEXT_FILL);

        CSS_META_DATA_LIST = Collections.unmodifiableList(styleables);
    }

    @Override
    public List<CssMetaData<? extends Styleable, ?>> getCssMetaData() {
        return CSS_META_DATA_LIST;
    }

    public static List<CssMetaData<? extends Styleable, ?>> getClassCssMetaData() {
        return CSS_META_DATA_LIST;
    }

}
