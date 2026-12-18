package org.opentrafficsim.editor.extensions;

import java.rmi.RemoteException;
import java.util.function.Consumer;

import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.opentrafficsim.editor.MultiLineTextPanel;
import org.opentrafficsim.editor.MultiLineTextPanel.LongTextAdapter;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeRoot;

/**
 * Editor for any node that is ots:MultiLineString.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class MultiLineStringEditor implements EventListener, Consumer<XsdTreeNode>
{

    /** Editor. */
    private OtsEditor editor;

    /** Root. */
    private XsdTreeNodeRoot root;

    /**
     * Constructor.
     * @param editor editor.
     * @throws RemoteException if listener cannot be added.
     */
    public MultiLineStringEditor(final OtsEditor editor) throws RemoteException
    {
        editor.addListener(this, OtsEditor.NEW_FILE);
        this.editor = editor;
    }

    @Override
    public void notify(final Event event)
    {
        if (event.getType().equals(OtsEditor.NEW_FILE))
        {
            if (this.root != null)
            {
                this.root.removeListener(this, XsdTreeNodeRoot.NODE_CREATED);
            }
            this.root = (XsdTreeNodeRoot) event.getContent();
            this.root.addListener(this, XsdTreeNodeRoot.NODE_CREATED);
        }
        else if (event.getType().equals(XsdTreeNodeRoot.NODE_CREATED))
        {
            XsdTreeNode node = (XsdTreeNode) ((Object[]) event.getContent())[0];
            if (node.isType("ots:MultiLineString"))
            {
                node.addConsumer("Edit text...", this);
            }
        }
    }

    @Override
    public void accept(final XsdTreeNode t)
    {
        MultiLineTextPanel textPanel = (MultiLineTextPanel) this.editor.getTab("Text").get();
        textPanel.claim(new LongTextAdapter()
        {
            @Override
            public String getText()
            {
                return t.getValue();
            }

            @Override
            public void setText(final String text)
            {
                t.setValue(text);
            }

            @Override
            public XsdTreeNode getSourceNode()
            {
                return t;
            }
        });
        this.editor.focusTab("Text");
    }

}
