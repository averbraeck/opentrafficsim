package org.opentrafficsim.editor.decoration.validation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.djutils.event.Event;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdPaths;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.decoration.AbstractNodeDecoratorRemove;
import org.opentrafficsim.editor.decoration.validation.RoadLayoutElementValidator.LayoutCoupling;
import org.opentrafficsim.editor.decoration.validation.RoadLayoutElementValidator.RoadLayoutElementAttribute;

/**
 * Checks that attribute TrafficLightId can be found on link under attribute Link (with keyref) having the same lane under
 * attribute Lane. This class relies on a {@code RoadLayoutElementValidator} to validate the Lane attribute with the Link
 * attribute, which will invalidate the node if either attribute is changed. This second validator is created in the constructor
 * of this validator.
 * <p>
 * Copyright (c) 2024-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class TrafficLightValidator extends AbstractNodeDecoratorRemove implements CoupledValidator
{

    /** Ordering id. **/
    private final long orderingId = NEXT_ID.incrementAndGet();

    /** All nodes bing validated. */
    private final Set<XsdTreeNode> validatingNodes = new LinkedHashSet<>();

    /** SignalGroup.TrafficLight to Link.TrafficLights.TrafficLight coupling. */
    private final Map<XsdTreeNode, XsdTreeNode> coupledNodes = new LinkedHashMap<>();

    /** Boolean supplier with logic on when to ignore validation. */
    private final Supplier<Boolean> ignoreValidation;

    /**
     * Constructor.
     * @param editor editor.
     * @param path path.
     */
    public TrafficLightValidator(final OtsEditor editor, final String path)
    {
        super(editor, (n) -> n.getPathString().endsWith(path) || n.getPathString().equals(XsdPaths.TRAFFIC_LIGHT));
        new RoadLayoutElementValidator(editor, path, LayoutCoupling.LINK_ATTRIBUTE, RoadLayoutElementAttribute.LANE);
        this.ignoreValidation = editor::ignoreChanges;
    }

    @Override
    public void notifyCreated(final XsdTreeNode node)
    {
        if (!node.getPathString().equals(XsdPaths.TRAFFIC_LIGHT))
        {
            // Validated node
            this.validatingNodes.add(node);
            node.addAttributeValidator("TrafficLightId", this);
        }
        // Validated node or traffic light node
        node.addListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
    }

    @Override
    public void notifyRemoved(final XsdTreeNode node)
    {
        this.validatingNodes.remove(node);
        node.removeListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
    }

    @Override
    public void notify(final Event event)
    {
        if (event.getType().equals(XsdTreeNode.ATTRIBUTE_CHANGED))
        {
            Object[] content = (Object[]) event.getContent();
            XsdTreeNode node = (XsdTreeNode) content[0];
            if (node.getPathString().equals(XsdPaths.TRAFFIC_LIGHT))
            {
                // Traffic light node
                if ("Id".equals(content[1]))
                {
                    if (getCouplings().containsValue(node))
                    {
                        // Id changed on coupled node
                        String newId = node.getId();
                        for (Entry<XsdTreeNode, XsdTreeNode> entry : getCouplings().entrySet())
                        {
                            if (entry.getValue().equals(node))
                            {
                                CoupledValidator.setAttributeIfNotNull(entry.getKey(), "TrafficLightId", newId);
                            }
                        }
                    }

                    // Id changed on traffic light, any could couple to this
                    this.validatingNodes.forEach((n) -> n.invalidate());
                }
            }
            else
            {
                // Id change on validated node
                node.invalidate();
            }
        }
        else
        {
            super.notify(event);
        }
    }

    @Override
    public boolean ignoreValidation()
    {
        return this.ignoreValidation.get();
    }

    @Override
    public Optional<String> validateDelegate(final XsdTreeNode node)
    {
        String trafficLightId = node.getAttributeValueOrDefault("TrafficLightId");
        if (trafficLightId != null && !trafficLightId.isEmpty())
        {
            Optional<XsdTreeNode> linkNode = node.getCoupledNodeAttribute("Link");
            if (linkNode.isEmpty())
            {
                removeCoupling(node);
                return Optional.of("Unable to find traffic light due to invalid Link value.");
            }
            String lane = lane(node);
            if (lane == null)
            {
                removeCoupling(node);
                return Optional.of("Unable to find traffic light due to missing Lane value.");
            }
            for (XsdTreeNode child : findLinkTrafficLights(linkNode.get()))
            {
                if (lane.equals(lane(child)) && trafficLightId.equals(child.getId()))
                {
                    addCoupling(node, child);
                    return Optional.empty();
                }
            }
            removeCoupling(node);
            return Optional.of("There is no traffic light with id " + trafficLightId + " on link "
                    + node.getAttributeValueOrDefault("Link") + " at lane " + lane + ".");
        }
        // let default missing required value message notify about a missing id
        removeCoupling(node);
        return Optional.empty();
    }

    @Override
    public Optional<List<String>> getOptions(final XsdTreeNode node, final Object field)
    {
        Optional<XsdTreeNode> linkNode = node.getCoupledNodeAttribute("Link");
        if (linkNode.isPresent())
        {
            String lane = lane(node);
            if (lane != null)
            {
                List<String> options = new ArrayList<>();
                for (XsdTreeNode child : findLinkTrafficLights(linkNode.get()))
                {
                    if (lane.equals(lane(child)))
                    {
                        options.add(child.getId());
                    }
                }
                return Optional.of(options);
            }
        }
        return Optional.empty();
    }

    /**
     * Returns the active traffic lights below a link, irrespective of the grouping element that holds them.
     * @param linkNode link node
     * @return active traffic light nodes below the link
     */
    private static List<XsdTreeNode> findLinkTrafficLights(final XsdTreeNode linkNode)
    {
        List<XsdTreeNode> result = new ArrayList<>();
        for (XsdTreeNode child : linkNode.getChildren())
        {
            if (!child.isActive())
            {
                continue;
            }
            if (child.getPathString().equals(XsdPaths.TRAFFIC_LIGHTS))
            {
                for (XsdTreeNode trafficLight : child.getChildren())
                {
                    if (trafficLight.isActive() && trafficLight.getPathString().equals(XsdPaths.TRAFFIC_LIGHT))
                    {
                        result.add(trafficLight);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Returns the interpreted Lane value of a node.
     * @param node node to get the Lane value from
     * @return interpreted Lane value, or {@code null} if the value is missing or invalid
     */
    private static String lane(final XsdTreeNode node)
    {
        return node.evaluateAttribute("Lane", String.class);
    }

    @Override
    public Map<XsdTreeNode, XsdTreeNode> getCouplings()
    {
        return this.coupledNodes;
    }

    @Override
    public long getOrderingId()
    {
        return this.orderingId;
    }

}
