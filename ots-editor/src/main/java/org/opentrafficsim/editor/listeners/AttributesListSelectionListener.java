package org.opentrafficsim.editor.listeners;

import javax.swing.JTable;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;

import org.opentrafficsim.editor.AttributesTableModel;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdTreeNode;

/**
 * Listener for events when an attribute is selected in the table. This listener:
 * <ul>
 * <li>Translates Swing row selection changes to selected-attribute updates in {@code EditorSelectionModel}.</li>
 * <li>Does not own node/coupling listeners; coupling updates are centralized in {@code EditorSelectionModel}.</li>
 * </ul>
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class AttributesListSelectionListener implements ListSelectionListener
{

    /** Editor. */
    private final OtsEditor editor;

    /** Table with attributes. */
    private final JTable attributesTable;

    /**
     * Constructor.
     * @param editor editor.
     * @param attributesTable table with attributes.
     */
    public AttributesListSelectionListener(final OtsEditor editor, final JTable attributesTable)
    {
        this.editor = editor;
        this.attributesTable = attributesTable;
    }

    @Override
    public void valueChanged(final ListSelectionEvent e)
    {
        if (e.getValueIsAdjusting())
        {
            return;
        }
        int index = this.attributesTable.getSelectedRow();
        XsdTreeNode node = ((AttributesTableModel) this.attributesTable.getModel()).getNode();
        if (node == null)
        {
            return;
        }
        if (index >= 0 && index < node.attributeCount())
        {
            this.editor.getSelectionModel().setSelectedAttribute(node.getAttributeNameByIndex(index));
        }
        else
        {
            this.editor.getSelectionModel().setSelectedAttribute(null);
        }
    }

}
