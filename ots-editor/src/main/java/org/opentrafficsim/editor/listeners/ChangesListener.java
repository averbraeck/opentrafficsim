package org.opentrafficsim.editor.listeners;

import java.util.HashMap;
import java.util.Map;

import javax.swing.JComboBox;

import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.EventType;
import org.opentrafficsim.base.OtsRuntimeException;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.ScenarioWrapper;
import org.opentrafficsim.editor.XsdPaths;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeRoot;

/**
 * Listener to all changes. This listener:
 * <ul>
 * <li>Notifies the user subtly that changes were made by adding a "*" in the title bar.</li>
 * <li>Keeps the scenario drop down list up to date.</li>
 * </ul>
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class ChangesListener implements EventListener
{

    /** Event types on all nodes that constitute a change. */
    private static final EventType[] NODE_EVENT_TYPES = {XsdTreeNode.MOVED, XsdTreeNode.VALUE_CHANGED,
            XsdTreeNode.OPTION_CHANGED, XsdTreeNode.ATTRIBUTE_CHANGED, XsdTreeNode.ACTIVATION_CHANGED};

    /** Subscriptions to nodes and root lifecycle events. */
    private final Subscriptions subscriptions = new Subscriptions();

    /** Subscriptions to scenario names, by scenario node. */
    private final Map<XsdTreeNode, AutoCloseable> scenarioNameSubscriptions = new HashMap<>();

    /** Editor. */
    private final OtsEditor editor;

    /** Scenario selection. */
    private final JComboBox<ScenarioWrapper> scenario;

    /** Sub-listener to update scenario name as the user types. */
    private final EventListener scenarioNameListener;

    /**
     * Constructor.
     * @param editor editor.
     * @param root root of the tree to listen to.
     * @param scenario scenario drop down list.
     */
    public ChangesListener(final OtsEditor editor, final XsdTreeNodeRoot root, final JComboBox<ScenarioWrapper> scenario)
    {
        this.editor = editor;
        this.scenario = scenario;
        this.scenarioNameListener = (event) -> this.scenario.repaint();
        this.subscriptions.add(Subscriptions.subtree(root, this, NODE_EVENT_TYPES));
        this.subscriptions.add(Subscriptions.created(root, (node) -> true, this::nodeCreated));
        this.subscriptions.add(Subscriptions.removed(root, (node) -> true, this::nodeRemoved));
    }

    /**
     * Destroy this listener and remove all subscriptions.
     */
    public void destroy()
    {
        this.subscriptions.close();
        for (AutoCloseable subscription : this.scenarioNameSubscriptions.values())
        {
            close(subscription);
        }
        this.scenarioNameSubscriptions.clear();
    }

    @Override
    public void notify(final Event event)
    {
        if (event.getType().equals(XsdTreeNode.MOVED))
        {
            XsdTreeNode node = (XsdTreeNode) ((Object[]) event.getContent())[0];
            if (node.getPathString().equals(XsdPaths.SCENARIO))
            {
                for (int i = 0; i < this.scenario.getItemCount(); i++)
                {
                    ScenarioWrapper scenarioWrapper = this.scenario.getItemAt(i);
                    if (scenarioWrapper.isScenario(node))
                    {
                        ScenarioWrapper selected = this.scenario.getItemAt(this.scenario.getSelectedIndex());
                        this.scenario.removeItemAt(i);
                        this.scenario.insertItemAt(scenarioWrapper, node.getParent().getChildren().indexOf(node));
                        this.scenario.setSelectedItem(selected);
                        break;
                    }
                }
            }
        }
        else if (event.getType().equals(XsdTreeNode.ACTIVATION_CHANGED))
        {
            Object[] content = ((Object[]) event.getContent());
            XsdTreeNode node = (XsdTreeNode) content[0];
            if (node.getPathString().equals(XsdPaths.SCENARIOS))
            {
                boolean activated = (boolean) content[1];
                for (XsdTreeNode child : node.getChildren())
                {
                    if (child.getNodeName().equals("Scenario"))
                    {
                        if (activated)
                        {
                            insertScenario(child);
                        }
                        else
                        {
                            removeScenario(child);
                        }
                    }
                }
            }
        }
        this.editor.setUnsavedChanges(true);
    }

    /**
     * Handles a created node.
     * @param node created node.
     */
    private void nodeCreated(final XsdTreeNode node)
    {
        if (node.getPathString().equals(XsdPaths.SCENARIO))
        {
            insertScenario(node);
        }
        this.editor.setUnsavedChanges(true);
    }

    /**
     * Handles a removed node.
     * @param node removed node.
     */
    private void nodeRemoved(final XsdTreeNode node)
    {
        if (node.getPathString().equals(XsdPaths.SCENARIO))
        {
            removeScenario(node);
        }
        this.editor.setUnsavedChanges(true);
    }

    /**
     * Insert scenario node in drop down list.
     * @param node scenario node Ots.Scenarios.Scenario.
     */
    private void insertScenario(final XsdTreeNode node)
    {
        int index = 0;
        ScenarioWrapper itemOfNode = null;
        for (XsdTreeNode child : node.getParent().getChildren())
        {
            if (child.getPathString().equals(XsdPaths.SCENARIO))
            {
                index++;
                if (child.equals(node))
                {
                    itemOfNode = this.scenario.getItemAt(index);
                    break;
                }
            }
        }
        // inserted at end, or in between (else item already in scenario list)
        if (itemOfNode == null || !itemOfNode.scenarioNode().equals(node))
        {
            this.scenario.insertItemAt(new ScenarioWrapper(node), index);
            AutoCloseable previous =
                    this.scenarioNameSubscriptions.put(node,
                            Subscriptions.on(node, XsdTreeNode.ATTRIBUTE_CHANGED, this.scenarioNameListener));
            if (previous != null)
            {
                close(previous);
            }
        }
    }

    /**
     * Remove scenario node from drop down list.
     * @param node scenario node Ots.Scenarios.Scenario.
     */
    private void removeScenario(final XsdTreeNode node)
    {
        for (int i = 0; i < this.scenario.getItemCount(); i++)
        {
            if (this.scenario.getItemAt(i).isScenario(node))
            {
                this.scenario.removeItemAt(i);
                break;
            }
        }
        AutoCloseable subscription = this.scenarioNameSubscriptions.remove(node);
        if (subscription != null)
        {
            close(subscription);
        }
    }

    /**
     * Closes a subscription.
     * @param subscription subscription to close.
     */
    private void close(final AutoCloseable subscription)
    {
        try
        {
            subscription.close();
        }
        catch (Exception exception)
        {
            throw new OtsRuntimeException("Unexpected exception while closing subscription.", exception);
        }
    }

}
