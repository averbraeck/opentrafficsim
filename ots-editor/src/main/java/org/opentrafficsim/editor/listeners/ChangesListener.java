package org.opentrafficsim.editor.listeners;

import java.util.HashMap;
import java.util.Map;

import javax.swing.JComboBox;
import javax.swing.SwingUtilities;

import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.opentrafficsim.base.OtsRuntimeException;
import org.opentrafficsim.editor.EdtQueue;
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

    /** Whether this listener has been destroyed. Deferred work checks this, as it may run after a new file was initialized. */
    private volatile boolean destroyed;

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
        this.scenarioNameListener = (event) -> runOnEdt(this.scenario::repaint);
        this.subscriptions.add(Subscriptions.subtree(root, this, Subscriptions.NODE_EVENT_TYPES));
        this.subscriptions.add(Subscriptions.created(root, (node) -> true, this::nodeCreated));
        this.subscriptions.add(Subscriptions.removed(root, (node) -> true, this::nodeRemoved));
    }

    /**
     * Destroy this listener and remove all subscriptions.
     */
    public void destroy()
    {
        this.destroyed = true;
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
                runOnEdt(() -> moveScenario(node));
            }
        }
        else if (event.getType().equals(XsdTreeNode.ACTIVATION_CHANGED))
        {
            Object[] content = ((Object[]) event.getContent());
            XsdTreeNode node = (XsdTreeNode) content[0];
            if (node.getPathString().equals(XsdPaths.SCENARIOS))
            {
                boolean activated = (boolean) content[1];
                runOnEdt(() -> updateActivatedScenarios(node, activated));
            }
        }
        this.editor.setUnsavedChanges(true);
    }

    /**
     * Moves a scenario in the drop down list after the node was moved in the tree.
     * @param node scenario node Ots.Scenarios.Scenario.
     */
    private void moveScenario(final XsdTreeNode node)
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

    /**
     * Adds or removes the scenario nodes of a scenarios node to or from the drop down list.
     * @param node scenarios node Ots.Scenarios.
     * @param activated whether the scenarios node was activated or deactivated.
     */
    private void updateActivatedScenarios(final XsdTreeNode node, final boolean activated)
    {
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

    /**
     * Handles a created node.
     * @param node created node.
     */
    private void nodeCreated(final XsdTreeNode node)
    {
        if (node.getPathString().equals(XsdPaths.SCENARIO))
        {
            runOnEdt(() -> insertScenario(node));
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
            runOnEdt(() -> removeScenario(node));
        }
        this.editor.setUnsavedChanges(true);
    }

    /**
     * Runs work that touches the drop down list on the EDT. While a file is loading on a background thread, the work is held
     * until the load is complete (see {@link EdtQueue}), as it reads the data structure. Work is ignored if this listener was
     * destroyed meanwhile, e.g. because a new file was initialized.
     * @param runnable work to run on the EDT.
     */
    private void runOnEdt(final Runnable runnable)
    {
        Runnable guarded = () ->
        {
            if (!this.destroyed)
            {
                runnable.run();
            }
        };
        if (this.editor.isLoading() || !SwingUtilities.isEventDispatchThread())
        {
            EdtQueue.invokeLater(guarded);
        }
        else
        {
            guarded.run();
        }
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
