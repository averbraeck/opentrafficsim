package org.opentrafficsim.editor.extensions;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;

import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.opentrafficsim.animation.data.util.IconUtil;
import org.opentrafficsim.editor.EditorSelectionModel.SelectionSnapshot;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdTreeNode;

/**
 * Editor for OD.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class OdEditor implements EventListener
{

    /** Editor. */
    private final OtsEditor editor;

    /**
     * Constructor.
     * @param editor editor.
     */
    public OdEditor(final OtsEditor editor)
    {
        Icon odIcon = IconUtil.of("Table24.png").imageSize(18, 18).get();
        editor.addTab("OD", odIcon, buildOdPane(), null);
        editor.addListener(this, OtsEditor.SELECTION_CHANGED);
        this.editor = editor;
    }

    /**
     * Temporary stub to create OD pane.
     * @return component.
     */
    private static JComponent buildOdPane()
    {
        JLabel od = new JLabel("od");
        od.setOpaque(true);
        od.setHorizontalAlignment(JLabel.CENTER);
        return od;
    }

    @Override
    public void notify(final Event event)
    {
        // TODO: this is a dummy implementation
        if (event.getType().equals(OtsEditor.SELECTION_CHANGED))
        {
            JLabel label = ((JLabel) this.editor.getTab("OD").get());
            SelectionSnapshot selection = (SelectionSnapshot) event.getContent();
            XsdTreeNode node = selection.selectedNode();
            if (node == null)
            {
                label.setText("od");
                return;
            }
            if (node.getPathString().startsWith("Ots.Demand.Od"))
            {
                label.setText(node.getPathString());
            }
            else
            {
                label.setText("od");
            }
        }
    }

}
