package org.opentrafficsim.editor.extensions.map;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import org.djunits.value.vdouble.scalar.Length;
import org.djutils.event.Event;
import org.djutils.exceptions.Throw;
import org.opentrafficsim.editor.ChildNodeFinder;
import org.opentrafficsim.editor.EdtQueue;
import org.opentrafficsim.editor.EvalWrapper;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.extensions.Adapters;
import org.opentrafficsim.editor.listeners.NodeBinding;
import org.opentrafficsim.editor.listeners.RebindableSubscriptions;
import org.opentrafficsim.editor.listeners.Subscriptions;
import org.opentrafficsim.road.network.factory.xml.utils.RoadLayoutOffsets;
import org.opentrafficsim.road.network.factory.xml.utils.RoadLayoutOffsets.CseData;
import org.opentrafficsim.road.network.factory.xml.utils.RoadLayoutOffsets.OffsetElement;

/**
 * Listens to changes in a road layout. Notifies all listeners that need to repaint. This also provides the offsets of the road
 * layout.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class RoadLayoutListener extends DataListener<Map<XsdTreeNode, CseData>>
{

    /** Subscriptions per stripe. */
    private final Map<XsdTreeNode, NodeBinding> stripeBindings = new LinkedHashMap<>();

    /** Subscriptions. */
    private final Subscriptions subscriptions = new Subscriptions();

    /**
     * Constructor.
     * @param layoutNode node of the layout, either in definitions or under a link.
     * @param editorMap editor map
     * @param eval evaluator wrapper
     */
    public RoadLayoutListener(final XsdTreeNode layoutNode, final EditorMap editorMap, final EvalWrapper eval)
    {
        super(layoutNode, eval);
        this.subscriptions.add(Subscriptions.created(layoutNode, (n) -> n.getNodeName().equals("Stripe"), this::addStripe));
        this.subscriptions.add(Subscriptions.removed(layoutNode, (n) -> n.getNodeName().equals("Stripe"), this::removeStripe));
        this.subscriptions
                .add(Subscriptions.on(editorMap, EditorMap.STRIPETYPE_AVAILABILITY_CHANGED, this::stripeAvailabilityChanged));
    }

    /**
     * Add stripe node that is under the road layout node.
     * @param node stripe node
     */
    private void addStripe(final XsdTreeNode node)
    {
        NodeBinding stripeBinding = this.stripeBindings.computeIfAbsent(node, (n) ->
        {
            NodeBinding binding = new NodeBinding(n);
            binding.addRebindable(
                    RebindableSubscriptions.rebindableSubtree(() -> n.getCoupledNodeAttribute("StripeType").orElse(null),
                            (event) -> stripeChanged(n, event), Subscriptions.NODE_EVENT_TYPES));
            return binding;
        });
        EdtQueue.invokeLater(stripeBinding::rebind);
        fireChange();
    }

    /**
     * Notify that a change was made to a stripe.
     * @param stripe stripe node
     * @param event event on stripe node or any node under it
     */
    private void stripeChanged(final XsdTreeNode stripe, final Event event)
    {
        if (XsdTreeNode.ATTRIBUTE_CHANGED.equals(event.getType()) && event.getContent() instanceof Object[] arr
                && arr.length > 1 && arr[0] instanceof XsdTreeNode node && node.getNodeName().equals("StripeType")
                && "Id".equals(arr[1]))
        {
            NodeBinding binding = this.stripeBindings.get(stripe);
            if (binding != null)
            {
                EdtQueue.invokeLater(binding::rebind);
            }
        }
        fireChange();
    }

    /**
     * Remove stripe node that is under the road layout node.
     * @param node stripe node
     */
    private void removeStripe(final XsdTreeNode node)
    {
        NodeBinding stripeBinding = this.stripeBindings.remove(node);
        if (stripeBinding != null)
        {
            stripeBinding.close();
        }
        fireChange();
    }

    /**
     * Respond to the {@link EditorMap} notifying a stripe's availability has changed (created, removed, activation changed, or
     * Id changed).
     * @param event event
     */
    private void stripeAvailabilityChanged(final Event event)
    {
        this.stripeBindings.values().forEach((b) -> b.rebind());
        fireChange();
    }

    @Override
    protected void destroyData()
    {
        getData().clear();
        this.stripeBindings.values().forEach((b) -> b.close());
        this.subscriptions.close();
    }

    @Override
    protected boolean canBeIgnored(final XsdTreeNode node)
    {
        return node.getNodeName().equals("SpeedLimit");
    }

    /**
     * Returns the offsets of the layout this listener is listening to. This is cached so defined road layouts can be
     * efficiently used.
     * @return offsets.
     */
    @Override
    Map<XsdTreeNode, CseData> calculateData()
    {
        Map<XsdTreeNode, CseData> cseData = new LinkedHashMap<>();
        List<CseData> cseList = new ArrayList<>();
        Map<Object, Integer> indices = new LinkedHashMap<>();
        List<XsdTreeNode> children =
                getNode().getParent() != null && getNode().getChildCount() > 0 ? getNode().getChildren() : new ArrayList<>();
        Iterator<OffsetElement> iterator = new OffsetElementIterator(children);
        if (iterator.hasNext())
        {
            RoadLayoutOffsets.calculateOffsets(iterator, cseList, indices);
        }
        for (Entry<Object, Integer> entry : indices.entrySet())
        {
            cseData.put((XsdTreeNode) entry.getKey(), cseList.get(entry.getValue()));
        }
        return cseData;
    }

    /**
     * Obtain a {@code Length} from the value of the given node. This method will return {@code null} for invalid values.
     * @param valueNode node with value that is a length.
     * @return value of the given node.
     */
    private Length getLength(final XsdTreeNode valueNode)
    {
        try
        {
            return valueNode.isActive() ? Adapters.get(Length.class).unmarshal(valueNode.getValueOrDefault()).get(getEval())
                    : null;
        }
        catch (RuntimeException exception)
        {
            // probably an invalid length value specified
            return null;
        }
    }

    /**
     * Iterator over offset elements.
     */
    private final class OffsetElementIterator implements Iterator<OffsetElement>
    {
        /** Children. */
        private final List<XsdTreeNode> children;

        /** Index. */
        private int index = 0;

        /** Cached start width. */
        private Length widthStart;

        /** Cached end width. */
        private Length widthEnd;

        /** Cached start offset. */
        private Length offsetStart;

        /** Cached end offset. */
        private Length offsetEnd;

        /**
         * Constructor.
         * @param children children
         */
        private OffsetElementIterator(final List<XsdTreeNode> children)
        {
            this.children = children;
        }

        @Override
        public boolean hasNext()
        {
            if (this.index >= this.children.size())
            {
                return false;
            }
            while (!this.children.get(this.index).isValid() || !this.children.get(this.index).isActive()
                    || this.children.get(this.index).getNodeName().equals("SpeedLimit"))
            {
                this.index++;
                if (this.index >= this.children.size())
                {
                    return false;
                }
            }

            // the following performs a further check whether the next element is ready
            try
            {
                XsdTreeNode node = this.children.get(this.index);
                ChildNodeFinder finder = new ChildNodeFinder(this.children.get(this.index));
                if (node.getNodeName().equals("Stripe"))
                {
                    this.widthStart = Length.ZERO;
                    this.widthEnd = Length.ZERO;
                    if (finder.hasActiveChild("CenterOffset"))
                    {
                        this.offsetStart = getLength(finder.get());
                        this.offsetEnd = this.offsetStart;
                    }
                    else if (finder.hasActiveChild("CenterOffsetStart"))
                    {
                        this.offsetStart = getLength(finder.get());
                        this.offsetEnd = finder.hasActiveChild("CenterOffsetEnd") ? getLength(finder.get()) : null;
                    }
                    else
                    {
                        this.offsetStart = null;
                        this.offsetEnd = null;
                    }
                }
                else
                {
                    if (finder.hasActiveChild("Width"))
                    {
                        this.widthStart = getLength(finder.get());
                        this.widthEnd = this.widthStart;
                    }
                    else
                    {
                        this.widthStart = finder.hasActiveChild("WidthStart") ? getLength(finder.get()) : null;
                        this.widthEnd = finder.hasActiveChild("WidthEnd") ? getLength(finder.get()) : null;
                    }
                    Length halfWidthStart = this.widthStart.times(0.5);
                    Length halfWidthEnd = this.widthEnd.times(0.5);

                    if (finder.hasActiveChild("CenterOffset"))
                    {
                        this.offsetStart = getLength(finder.get());
                        this.offsetEnd = this.offsetStart;
                    }
                    else if (finder.hasActiveChild("LeftOffset"))
                    {
                        Length leftOffset = getLength(finder.get());
                        this.offsetStart = leftOffset.minus(halfWidthStart);
                        this.offsetEnd = leftOffset.minus(halfWidthEnd);
                    }
                    else if (finder.hasActiveChild("RightOffset"))
                    {
                        Length rightOffset = getLength(finder.get());
                        this.offsetStart = rightOffset.plus(halfWidthStart);
                        this.offsetEnd = rightOffset.plus(halfWidthEnd);
                    }
                    else
                    {
                        if (finder.hasActiveChild("CenterOffsetStart"))
                        {
                            this.offsetStart = getLength(finder.get());
                        }
                        else if (finder.hasActiveChild("LeftOffsetStart"))
                        {
                            this.offsetStart = getLength(finder.get()).minus(halfWidthStart);
                        }
                        else if (finder.hasActiveChild("RightOffsetStart"))
                        {
                            this.offsetStart = getLength(finder.get()).plus(halfWidthStart);
                        }
                        else
                        {
                            this.offsetStart = null;
                        }

                        if (finder.hasActiveChild("CenterOffsetEnd"))
                        {
                            this.offsetEnd = getLength(finder.get());
                        }
                        else if (finder.hasActiveChild("LeftOffsetEnd"))
                        {
                            this.offsetEnd = getLength(finder.get()).minus(halfWidthEnd);
                        }
                        else if (finder.hasActiveChild("RightOffsetEnd"))
                        {
                            this.offsetEnd = getLength(finder.get()).plus(halfWidthEnd);
                        }
                        else
                        {
                            this.offsetEnd = null;
                        }
                    }
                }
            }
            catch (Exception e)
            {
                // node is being copied, or some other intermediate state that is incomplete
                this.index++;
                return hasNext();
            }

            return true;
        }

        @Override
        public OffsetElement next()
        {
            Throw.when(!hasNext(), IllegalStateException.class, "Iterator does not have a next element.");
            XsdTreeNode node = this.children.get(this.index++);
            return new OffsetElement(this.widthStart, this.widthEnd, this.offsetStart, this.offsetEnd, node);
        }
    }

}
