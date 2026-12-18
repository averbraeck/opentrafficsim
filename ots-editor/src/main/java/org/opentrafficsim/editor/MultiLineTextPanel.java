package org.opentrafficsim.editor;

import java.awt.BorderLayout;
import java.awt.Font;
import java.util.LinkedHashSet;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AbstractDocument;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;

import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.opentrafficsim.editor.Undo.ActionType;
import org.opentrafficsim.swing.gui.AppearanceControl;

/**
 * Multi-line text panel.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved.<br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * @author Wouter Schakel
 */
public class MultiLineTextPanel extends JPanel implements EventListener
{

    /** Id. */
    private static final long serialVersionUID = 20261218L;

    /** Minimum milliseconds between edits before a next undo action is created. */
    private static final long UNDO_GAP_MS = 1500;

    /** Title text field. */
    private JLabel title;

    /** Text area. */
    private final JTextArea textArea = new AppearanceControlJTextArea();

    /** Scroll pane. */
    private final JScrollPane scroll;

    /** Root node. */
    private XsdTreeNodeRoot root;

    /** Adapter that claimed to panel. */
    private LongTextAdapter adapter;

    /** Time of last update. */
    private long lastUpdate = System.currentTimeMillis() - UNDO_GAP_MS;

    /** Ignore update during update from undo. */
    private boolean ignoreUpdate;

    /** Path nodes. */
    private Set<XsdTreeNode> pathNodes = new LinkedHashSet<>();

    /**
     * Constructor.
     * @param editor editor
     */
    public MultiLineTextPanel(final OtsEditor editor)
    {
        super(new BorderLayout());
        this.title = new JLabel();
        this.title.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
        this.textArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, this.textArea.getFont().getSize()));
        this.textArea.getDocument().addDocumentListener(new DocumentListener()
        {
            @Override
            public void removeUpdate(final DocumentEvent e)
            {
                updateSource(editor.getUndo());
            }

            @Override
            public void insertUpdate(final DocumentEvent e)
            {
                updateSource(editor.getUndo());
            }

            @Override
            public void changedUpdate(final DocumentEvent e)
            {
            }
        });
        editor.getUndo().addListener((e) ->
        {
            if (this.adapter == null)
            {
                return;
            }
            XsdTreeNode sourceNode = this.adapter.getSourceNode();
            if (sourceNode == null)
            {
                return;
            }
            @SuppressWarnings("unchecked")
            Set<XsdTreeNode> affectedUndoNodes = (Set<XsdTreeNode>) e.getContent();
            if (affectedUndoNodes.contains(sourceNode))
            {
                updateFromUndo();
            }
        }, Undo.UNDO_EVENT);
        editor.addListener((e) ->
        {
            if (this.root != null)
            {
                this.root.removeListener(this, XsdTreeNodeRoot.NODE_REMOVED);
            }
            this.root = (XsdTreeNodeRoot) e.getContent();
            this.root.addListener(this, XsdTreeNodeRoot.NODE_REMOVED);
            unclaim();
        }, OtsEditor.NEW_FILE);
        this.scroll = new JScrollPane(this.textArea, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        add(this.title, BorderLayout.NORTH);
        add(this.scroll, BorderLayout.CENTER);
    }

    /**
     * Applies an update due to undo/redo.
     */
    private void updateFromUndo()
    {
        // can't use undo.isIgnoreChanges() because event is fired after that is set back to false
        this.ignoreUpdate = true;
        try
        {
            applyDiff(this.textArea.getDocument(), this.adapter.getText());
        }
        catch (BadLocationException ex)
        {
            // cannot happen: offsets are computed from the document's own text
            throw new IllegalStateException(ex);
        }
        finally
        {
            this.ignoreUpdate = false;
        }
    }

    /**
     * Updates text in source due to change in editor.
     * @param undo undo
     */
    private void updateSource(final Undo undo)
    {
        if (this.adapter == null || this.ignoreUpdate)
        {
            return;
        }
        long t = System.currentTimeMillis();
        if (t - this.lastUpdate > UNDO_GAP_MS)
        {
            undo.startAction(ActionType.VALUE_CHANGE, this.adapter.getSourceNode(), null);
        }
        this.lastUpdate = t;
        this.adapter.setText(this.textArea.getText());
    }

    /**
     * Claim panel. The panel will listen to the source node provided by the adapter, and will un-claim the panel whenever it,
     * or one of its parents, is deactivated, deleted, or changed as option.
     * @param adapter adapter
     */
    @SuppressWarnings("checkstyle:hiddenfield")
    public void claim(final LongTextAdapter adapter)
    {
        unclaim();

        XsdTreeNode source = adapter.getSourceNode();
        XsdTreeNode a = source;
        while (a != null)
        {
            this.pathNodes.add(a);
            a.addListener(this, XsdTreeNode.ACTIVATION_CHANGED);
            a.addListener(this, XsdTreeNode.OPTION_CHANGED);
            a = a.getParent();
        }

        StringBuilder str = new StringBuilder();
        String sep = "";
        for (XsdTreeNode node : source.getPath())
        {
            str.append(sep);
            str.append(node.toString());
            sep = " / ";
        }
        this.title.setText(str.toString());
        this.textArea.setText(adapter.getText());
        this.textArea.setCaretPosition(0);
        this.adapter = adapter;
    }

    /**
     * Un-claims the panel.
     */
    private void unclaim()
    {
        for (XsdTreeNode pathNode : this.pathNodes)
        {
            pathNode.removeListener(this, XsdTreeNode.ACTIVATION_CHANGED);
            pathNode.removeListener(this, XsdTreeNode.OPTION_CHANGED);
            pathNode = pathNode.getParent();
        }
        this.title.setText(" ");
        this.ignoreUpdate = true;
        try
        {
            this.textArea.setText("");
        }
        finally
        {
            this.ignoreUpdate = false;
        }
        this.textArea.setCaretPosition(0);
        this.adapter = null;
        this.pathNodes.clear();
    }

    @Override
    public void notify(final Event event)
    {
        Object[] content = (Object[]) event.getContent();
        if (content == null || content.length == 0 || !this.pathNodes.contains(content[0]))
        {
            return;
        }
        unclaim();
    }

    /**
     * Updates the document so that it equals newText, changing only the part that differs. Must be called on the EDT.
     * @param doc document
     * @param newText new text
     * @return true if the document was changed
     * @throws BadLocationException on bad location
     */
    private static boolean applyDiff(final Document doc, final String newText) throws BadLocationException
    {
        String oldText = doc.getText(0, doc.getLength());
        if (oldText.equals(newText))
        {
            return false;
        }

        int oldLen = oldText.length();
        int newLen = newText.length();
        int maxPrefix = Math.min(oldLen, newLen);

        // common prefix
        int prefix = 0;
        while (prefix < maxPrefix && oldText.charAt(prefix) == newText.charAt(prefix))
        {
            prefix++;
        }

        // common suffix, which must not overlap the prefix
        int maxSuffix = maxPrefix - prefix;
        int suffix = 0;
        while (suffix < maxSuffix && oldText.charAt(oldLen - 1 - suffix) == newText.charAt(newLen - 1 - suffix))
        {
            suffix++;
        }

        // do not split a surrogate pair at either boundary
        if (prefix > 0 && Character.isHighSurrogate(oldText.charAt(prefix - 1)))
        {
            prefix--;
            // suffix may now overlap less, which is fine; it only shrinks the common area
        }
        if (suffix > 0 && Character.isLowSurrogate(oldText.charAt(oldLen - suffix)))
        {
            suffix--;
        }

        int removeLen = oldLen - prefix - suffix;
        String insert = newText.substring(prefix, newLen - suffix);

        if (doc instanceof AbstractDocument)
        {
            // a single atomic edit (one document event pair, one undo edit)
            ((AbstractDocument) doc).replace(prefix, removeLen, insert, null);
        }
        else
        {
            if (removeLen > 0)
            {
                doc.remove(prefix, removeLen);
            }
            if (!insert.isEmpty())
            {
                doc.insertString(prefix, insert, null);
            }
        }
        return true;
    }

    /**
     * Adapter to attach to multi-line text panel.
     */
    public interface LongTextAdapter
    {

        /**
         * Get text from source.
         * @return text from source
         */
        String getText();

        /**
         * Set text from editor in source.
         * @param text text from editor
         */
        void setText(String text);

        /**
         * Returns the source node. If this node or any of its parents is deactivated, deleted, or changed as option, the panel
         * will un-claim itself.
         * @return the source node
         */
        XsdTreeNode getSourceNode();

    }

    /**
     * Control background locally.
     */
    private static final class AppearanceControlJTextArea extends JTextArea implements AppearanceControl
    {

        /** Id. */
        private static final long serialVersionUID = 20261218L;

        @Override
        public boolean isForeground()
        {
            return true;
        }

    }

}
