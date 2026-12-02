package org.opentrafficsim.editor.listeners;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.EventProducer;
import org.djutils.event.EventType;
import org.djutils.event.reference.ReferenceType;
import org.djutils.exceptions.Throw;
import org.opentrafficsim.base.OtsRuntimeException;
import org.opentrafficsim.editor.EvalWrapper;
import org.opentrafficsim.editor.EvalWrapper.EvalListener;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeRoot;

/**
 * Registry and factory methods for reversible subscriptions. Static methods create subscription handles; an instance of this
 * class stores those handles and closes them in reverse order. Closing is idempotent; a subscription that is closed more than
 * once is only released once.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved.<br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class Subscriptions implements AutoCloseable
{

    /** Event types on all nodes that constitute a change. */
    public static final EventType[] NODE_EVENT_TYPES = {XsdTreeNode.MOVED, XsdTreeNode.VALUE_CHANGED,
            XsdTreeNode.OPTION_CHANGED, XsdTreeNode.ATTRIBUTE_CHANGED, XsdTreeNode.ACTIVATION_CHANGED};

    /** Subscriptions, in registration order. */
    private final Deque<AutoCloseable> subscriptions = new ArrayDeque<>();

    /** Whether these subscriptions have been closed. */
    private boolean closed;

    /**
     * Adds a reversible subscription.
     * @param subscription subscription
     * @return the subscription, for chaining
     */
    public AutoCloseable add(final AutoCloseable subscription)
    {
        Throw.whenNull(subscription, "subscription");
        checkOpen();
        this.subscriptions.addLast(subscription);
        return subscription;
    }

    @Override
    public void close()
    {
        if (this.closed)
        {
            return;
        }
        this.closed = true;
        OtsRuntimeException failure = null;
        while (!this.subscriptions.isEmpty())
        {
            try
            {
                this.subscriptions.removeLast().close();
            }
            catch (Exception exception)
            {
                if (failure == null)
                {
                    failure = new OtsRuntimeException("Unexpected exception while closing subscription.", exception);
                }
                else
                {
                    failure.addSuppressed(exception);
                }
            }
        }
        if (failure != null)
        {
            throw failure;
        }
    }

    /**
     * Closes a subscription, ignoring any exception that closing may throw. This is a best effort close.
     * @param subscription subscription, may be {@code null}
     */
    public static void closeQuietly(final AutoCloseable subscription)
    {
        if (subscription == null)
        {
            return;
        }
        try
        {
            subscription.close();
        }
        catch (final Exception exception)
        {
            // ignore exceptions while closing the subscription
        }
    }

    /**
     * Creates a subscription to an event producer using weak references.
     * @param source event producer
     * @param eventType event type
     * @param listener listener
     * @return handle that removes the listener
     */
    public static AutoCloseable on(final EventProducer source, final EventType eventType, final EventListener listener)
    {
        return on(source, eventType, listener, ReferenceType.WEAK);
    }

    /**
     * Creates a subscription to an event producer.
     * @param source event producer
     * @param eventType event type
     * @param listener listener
     * @param referenceType reference type
     * @return handle that removes the listener
     */
    public static AutoCloseable on(final EventProducer source, final EventType eventType, final EventListener listener,
            final ReferenceType referenceType)
    {
        Throw.whenNull(source, "source");
        Throw.whenNull(eventType, "eventType");
        Throw.whenNull(listener, "listener");
        Throw.whenNull(referenceType, "referenceType");
        source.addListener(listener, eventType, referenceType);
        return new ListenerHandle(() -> source.removeListener(listener, eventType));
    }

    /**
     * Creates a subscription to evaluator changes.
     * @param eval evaluator
     * @param listener evaluator listener
     * @return handle that removes the listener
     */
    public static AutoCloseable eval(final EvalWrapper eval, final EvalListener listener)
    {
        Throw.whenNull(eval, "eval");
        Throw.whenNull(listener, "listener");
        eval.addListener(listener);
        return new ListenerHandle(() -> eval.removeListener(listener));
    }

    /**
     * Creates a subscription to event types on a node using weak references.
     * @param node node
     * @param listener listener
     * @param types event types
     * @return handle that removes the listeners
     */
    public static AutoCloseable node(final XsdTreeNode node, final EventListener listener, final EventType... types)
    {
        return node(node, listener, ReferenceType.WEAK, types);
    }

    /**
     * Creates a subscription to event types on a node.
     * @param node node
     * @param listener listener
     * @param referenceType reference type
     * @param types event types
     * @return handle that removes the listeners
     */
    public static AutoCloseable node(final XsdTreeNode node, final EventListener listener, final ReferenceType referenceType,
            final EventType... types)
    {
        Throw.whenNull(node, "node");
        Throw.whenNull(listener, "listener");
        Throw.whenNull(referenceType, "referenceType");
        validateTypes(types);
        EventType[] eventTypes = Arrays.copyOf(types, types.length);
        for (EventType type : eventTypes)
        {
            node.addListener(listener, type, referenceType);
        }
        return new ListenerHandle(() ->
        {
            for (EventType type : eventTypes)
            {
                node.removeListener(listener, type);
            }
        });
    }

    /**
     * Creates a subscription to event types on a node and all its descendants, including existing nodes and nodes created
     * later. Descendants use weak references.
     * @param scope scope of the subtree, including the scope node itself
     * @param listener listener
     * @param types event types
     * @return handle that removes the listeners
     */
    public static AutoCloseable subtree(final XsdTreeNode scope, final EventListener listener, final EventType... types)
    {
        return subtree(scope, (node) -> true, listener, types);
    }

    /**
     * Creates a subscription to event types on accepted nodes in a subtree, including existing nodes and nodes created later.
     * Descendants use weak references.
     * @param scope scope of the subtree, including the scope node itself
     * @param accept predicate for nodes to listen to
     * @param listener listener
     * @param types event types
     * @return handle that removes the listeners
     */
    public static AutoCloseable subtree(final XsdTreeNode scope, final Predicate<XsdTreeNode> accept,
            final EventListener listener, final EventType... types)
    {
        return subtree(scope, accept, listener, ReferenceType.WEAK, types);
    }

    /**
     * Creates a subscription to event types on accepted nodes in a subtree, including existing nodes and nodes created later.
     * @param scope scope of the subtree, including the scope node itself
     * @param accept predicate for nodes to listen to
     * @param listener listener
     * @param referenceType reference type
     * @param types event types
     * @return handle that removes the listeners
     */
    public static AutoCloseable subtree(final XsdTreeNode scope, final Predicate<XsdTreeNode> accept,
            final EventListener listener, final ReferenceType referenceType, final EventType... types)
    {
        Throw.whenNull(scope, "scope");
        Throw.whenNull(accept, "accept");
        Throw.whenNull(listener, "listener");
        Throw.whenNull(referenceType, "referenceType");
        validateTypes(types);
        EventType[] eventTypes = Arrays.copyOf(types, types.length);
        XsdTreeNodeRoot root = scope.getRoot();
        Set<XsdTreeNode> listenedNodes = new LinkedHashSet<>();
        boolean[] closed = {false};

        EventListener lifecycleListener = (event) ->
        {
            if (closed[0])
            {
                return; // the subscription was closed while this event was being dispatched
            }
            XsdTreeNode eventNode = eventNode(event);
            if (!isInScope(scope, eventNode))
            {
                return;
            }
            if (XsdTreeNodeRoot.NODE_CREATED.equals(event.getType()))
            {
                if (accept.test(eventNode) && listenedNodes.add(eventNode))
                {
                    for (EventType type : eventTypes)
                    {
                        eventNode.addListener(listener, type, referenceType);
                    }
                }
            }
            else if (XsdTreeNodeRoot.NODE_REMOVED.equals(event.getType()) && listenedNodes.remove(eventNode))
            {
                for (EventType type : eventTypes)
                {
                    eventNode.removeListener(listener, type);
                }
            }
        };

        // NODE_CREATED is added after this, so existing nodes under scope are replayed to lifecycleListener.
        root.addListener(lifecycleListener, XsdTreeNodeRoot.NODE_REMOVED, ReferenceType.WEAK);
        root.addListener(lifecycleListener, XsdTreeNodeRoot.NODE_CREATED, ReferenceType.WEAK);

        return new ListenerHandle(() ->
        {
            closed[0] = true;
            for (XsdTreeNode eventNode : new LinkedHashSet<>(listenedNodes))
            {
                for (EventType type : eventTypes)
                {
                    eventNode.removeListener(listener, type);
                }
            }
            listenedNodes.clear();
            root.removeListener(lifecycleListener, XsdTreeNodeRoot.NODE_CREATED);
            root.removeListener(lifecycleListener, XsdTreeNodeRoot.NODE_REMOVED);
        });
    }

    /**
     * Creates a handle that acts on created nodes within a scope. Existing nodes are included through the root's creation event
     * replay.
     * @param scope scope, including the scope node itself
     * @param accept predicate for nodes to accept
     * @param onCreated action for an accepted created node
     * @return handle that removes the root listener
     */
    public static AutoCloseable created(final XsdTreeNode scope, final Predicate<XsdTreeNode> accept,
            final Consumer<XsdTreeNode> onCreated)
    {
        return lifecycle(scope, XsdTreeNodeRoot.NODE_CREATED, accept, onCreated);
    }

    /**
     * Creates a handle that acts on removed nodes within a scope.
     * @param scope scope, including the scope node itself
     * @param accept predicate for nodes to accept
     * @param onRemoved action for an accepted removed node
     * @return handle that removes the root listener
     */
    public static AutoCloseable removed(final XsdTreeNode scope, final Predicate<XsdTreeNode> accept,
            final Consumer<XsdTreeNode> onRemoved)
    {
        return lifecycle(scope, XsdTreeNodeRoot.NODE_REMOVED, accept, onRemoved);
    }

    /**
     * Listens to a root lifecycle event and dispatches accepted nodes within scope.
     * @param scope scope, including the scope node itself
     * @param eventType lifecycle event type
     * @param accept predicate for nodes to accept
     * @param action action for an accepted node
     * @return handle that removes the root listener
     */
    private static AutoCloseable lifecycle(final XsdTreeNode scope, final EventType eventType,
            final Predicate<XsdTreeNode> accept, final Consumer<XsdTreeNode> action)
    {
        Throw.whenNull(scope, "scope");
        Throw.whenNull(eventType, "eventType");
        Throw.whenNull(accept, "accept");
        Throw.whenNull(action, "action");
        XsdTreeNodeRoot root = scope.getRoot();

        EventListener listener = (event) ->
        {
            if (!eventType.equals(event.getType()))
            {
                return;
            }
            XsdTreeNode eventNode = eventNode(event);
            if (isInScope(scope, eventNode) && accept.test(eventNode))
            {
                action.accept(eventNode);
            }
        };

        root.addListener(listener, eventType, ReferenceType.WEAK);
        return new ListenerHandle(() -> root.removeListener(listener, eventType));
    }

    /**
     * Checks that subscriptions can still be added.
     */
    private void checkOpen()
    {
        Throw.when(this.closed, IllegalStateException.class, "Subscriptions have been closed.");
    }

    /**
     * Returns whether an event node is the scope or lies below it.
     * @param scope scope
     * @param node node to check
     * @return whether the event node is the scope or lies below it
     */
    private static boolean isInScope(final XsdTreeNode scope, final XsdTreeNode node)
    {
        return node.getPath().contains(scope);
    }

    /**
     * Returns the node from an event with node content.
     * @param event event
     * @return node from the event
     */
    private static XsdTreeNode eventNode(final Event event)
    {
        Object content = event.getContent();
        Throw.when(
                !(content instanceof Object[]) || ((Object[]) content).length == 0
                        || !(((Object[]) content)[0] instanceof XsdTreeNode),
                IllegalArgumentException.class, "Expected event content with a node.");
        return (XsdTreeNode) ((Object[]) content)[0];
    }

    /**
     * Validates event types.
     * @param types event types
     */
    private static void validateTypes(final EventType[] types)
    {
        Throw.whenNull(types, "types");
        Throw.when(types.length == 0, IllegalArgumentException.class, "At least one event type is required.");
        for (EventType type : types)
        {
            Throw.whenNull(type, "eventType");
        }
    }

    /**
     * Idempotent handle around a close action.
     */
    private static final class ListenerHandle implements AutoCloseable
    {

        /** Close action. */
        private final Runnable closeAction;

        /** Whether this handle has been closed. */
        private boolean closed;

        /**
         * Constructor.
         * @param closeAction close action
         */
        ListenerHandle(final Runnable closeAction)
        {
            this.closeAction = closeAction;
        }

        @Override
        public void close()
        {
            if (this.closed)
            {
                return;
            }
            this.closed = true;
            this.closeAction.run();
        }

    }

}
