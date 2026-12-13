package org.opentrafficsim.editor.extensions.map;

import java.util.Locale;
import java.util.Optional;

import org.djunits.value.vdouble.scalar.Length;
import org.djutils.draw.bounds.Bounds2d;
import org.djutils.draw.line.PolyLine2d;
import org.djutils.draw.line.Polygon2d;
import org.djutils.draw.point.DirectedPoint2d;
import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.reference.ReferenceType;
import org.opentrafficsim.animation.road.AbstractLineAnimation.LaneBasedObjectData;
import org.opentrafficsim.base.geometry.OtsShape;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.extensions.Adapters;
import org.opentrafficsim.editor.listeners.CoupledNodeRef;
import org.opentrafficsim.road.network.factory.xml.utils.ParseUtil;
import org.opentrafficsim.xml.bindings.types.LengthBeginEndType.LengthBeginEnd;

/**
 * Data class for objects that are drawn at a lane position. Nodes with a Link attribute follow that attribute automatically;
 * for other node types the parent node is the link. This class will listen to attributes Id, Link, Lane and Position, and
 * update visualization as needed. Attributes Id and Link are optional.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public abstract class MapLaneBasedObjectData extends MapData implements LaneBasedObjectData, EventListener
{

    /** Id. */
    private String id = "";

    /** Lane. */
    private String lane;

    /** Position as entered, e.g. END-20m. */
    private LengthBeginEnd position;

    /** Position from start. */
    private Length positionFromStart;

    /** Lane width. */
    private Length laneWidth;

    /** Location. */
    private DirectedPoint2d location;

    /** Bounds. */
    private Bounds2d bounds;

    /** Absolute contour. */
    private Polygon2d absoluteContour;

    /** Relative contour. */
    private Polygon2d relativeContour;

    /** Line on lane. */
    private PolyLine2d line;

    /** Reference to the node of the link. */
    private final CoupledNodeRef lastLinkNode;

    /** Link data on which this object listens for layout rebuilds. */
    private MapLinkData lastLinkData;

    /** Whether this data object has been destroyed. */
    private boolean destroyed;

    /**
     * Constructor.
     * @param map map.
     * @param node node.
     * @param editor editor.
     */
    public MapLaneBasedObjectData(final EditorMap map, final XsdTreeNode node, final OtsEditor editor)
    {
        super(map, node, editor);
        this.lastLinkNode =
                getNode().hasAttribute("Link") ? new CoupledNodeRef(getNode(), "Link", "Link", getEval(), this::linkNodeChanged)
                        : CoupledNodeRef.forParent(getNode(), this::linkNodeChanged);
        getNode().addListener(this, XsdTreeNode.ATTRIBUTE_CHANGED, ReferenceType.WEAK);
        if (getNode().isActive())
        {
            if (getNode().isIdentifiable())
            {
                notify(new Event(XsdTreeNode.ATTRIBUTE_CHANGED, new Object[] {getNode(), "Id", null}));
            }
            linkNodeChanged(this.lastLinkNode.get().orElse(null));
            notify(new Event(XsdTreeNode.ATTRIBUTE_CHANGED, new Object[] {getNode(), "Lane", null}));
            notify(new Event(XsdTreeNode.ATTRIBUTE_CHANGED, new Object[] {getNode(), "Position", null}));
        }
    }

    /**
     * Handles a change in the link node reference.
     * @param linkNode new link node, or {@code null} if the reference was cleared
     */
    private void linkNodeChanged(final XsdTreeNode linkNode)
    {
        if (this.lastLinkData != null)
        {
            this.lastLinkData.removeListener(this, MapLinkData.LAYOUT_REBUILT);
            this.lastLinkData = null;
        }
        if (linkNode != null)
        {
            Optional<MapData> data = getMap().getData(linkNode);
            if (data.orElse(null) instanceof MapLinkData linkData)
            {
                this.lastLinkData = linkData;
                linkData.addListener(this, MapLinkData.LAYOUT_REBUILT, ReferenceType.WEAK);
            }
        }
        setLocation();
        getMap().update();
    }

    @Override
    public void destroy()
    {
        this.destroyed = true;
        super.destroy();
        getNode().removeListener(this, XsdTreeNode.ATTRIBUTE_CHANGED);
        this.lastLinkNode.close();
        if (this.lastLinkData != null)
        {
            this.lastLinkData.removeListener(this, MapLinkData.LAYOUT_REBUILT);
            this.lastLinkData = null;
        }
    }

    @Override
    public Length getLaneWidth()
    {
        return this.laneWidth;
    }

    @Override
    public DirectedPoint2d getLocation()
    {
        return this.location;
    }

    @Override
    public Bounds2d getRelativeBounds()
    {
        return this.bounds;
    }

    @Override
    public Polygon2d getAbsoluteContour()
    {
        return this.absoluteContour;
    }

    @Override
    public Polygon2d getRelativeContour()
    {
        return this.relativeContour;
    }

    @Override
    public PolyLine2d getLine()
    {
        return this.line;
    }

    @Override
    public String getId()
    {
        return this.id;
    }

    /**
     * Returns an id in the form {linkId}.{laneId}.{id} or {linkId}.{laneId}@{position} if the id is empty.
     * @return id in link/lane/position form.
     */
    protected String getLinkLanePositionId()
    {
        StringBuilder str = new StringBuilder();
        String sep = "";
        XsdTreeNode linkNode = this.lastLinkNode.get().orElse(null);
        if (linkNode != null)
        {
            str.append(linkNode.getId());
            sep = ".";
        }
        if (this.lane != null)
        {
            str.append(sep).append(this.lane);
        }
        if (this.positionFromStart != null)
        {
            str.append(String.format(Locale.US, "@%.3fm", this.positionFromStart.si));
        }
        return str.toString();
    }

    @Override
    public void update()
    {
        if (this.destroyed)
        {
            return;
        }
        if (getNode().isIdentifiable())
        {
            this.id = getNode().getId() == null ? "" : getNode().getId();
        }
        Adapters.executeForAttribute((v) -> this.lane = v, getNode(), "Lane", String.class, this::setInvalid);
        Adapters.executeForAttribute((v) -> this.position = v, getNode(), "Position", LengthBeginEnd.class, this::setInvalid);
        setLocation();
        getMap().update();
    }

    @Override
    public void notify(final Event event)
    {
        if (this.destroyed)
        {
            return;
        }
        if (event.getType().equals(XsdTreeNode.ATTRIBUTE_CHANGED))
        {
            String attribute = (String) ((Object[]) event.getContent())[1];
            String value = getNode().getAttributeValueOrDefault(attribute);
            if ("Id".equals(attribute))
            {
                this.id = value == null ? "" : value;
            }
            else if ("Lane".equals(attribute))
            {
                Adapters.executeForAttribute((v) -> this.lane = v, getNode(), "Lane", String.class, this::setInvalid);
                setLocation();
            }
            else if ("Position".equals(attribute))
            {
                Adapters.executeForAttribute((v) -> this.position = v, getNode(), "Position", LengthBeginEnd.class,
                        this::setInvalid);
                setLocation();
            }
        }
        else
        {
            // MapLinkData.LAYOUT_REBUILT
            setLocation();
        }
        getMap().update();
    }

    /**
     * Return center line of the coupled lane.
     * @return center line of the coupled lane
     */
    public Optional<PolyLine2d> getLaneCenterLine()
    {
        XsdTreeNode linkNode = this.lastLinkNode.get().orElse(null);
        if (this.lane == null || linkNode == null)
        {
            return Optional.empty();
        }
        Optional<MapData> linkDataOptional = getMap().getData(linkNode);
        if (linkDataOptional.isEmpty())
        {
            return Optional.empty();
        }
        MapLinkData linkData = (MapLinkData) linkDataOptional.get();
        MapLaneData laneData = linkData.getLaneData(this.lane);
        if (laneData == null)
        {
            return Optional.empty();
        }
        return Optional.of(laneData.getCenterLine());
    }

    /**
     * Set the location from the coordinate and direction. Notify when invalid or valid.
     */
    private void setLocation()
    {
        XsdTreeNode linkNode = this.lastLinkNode.get().orElse(null);
        if (this.lane == null || this.position == null || linkNode == null)
        {
            setInvalid();
            return;
        }
        Optional<MapData> linkDataOptional = getMap().getData(linkNode);
        if (linkDataOptional.isEmpty())
        {
            setInvalid();
            return;
        }
        MapLinkData linkData = (MapLinkData) linkDataOptional.get();
        MapLaneData laneData = linkData.getLaneData(this.lane);
        if (laneData == null)
        {
            setInvalid();
            return;
        }
        this.positionFromStart =
                ParseUtil.parseLengthBeginEnd(this.position, Length.ofSI(laneData.getCenterLine().getLength()));

        this.laneWidth = laneData.getWidth(this.positionFromStart);
        double w45 = 0.45 * getLaneWidth().si;
        DirectedPoint2d point = laneData.getCenterLine().getLocationExtended(this.positionFromStart.si);
        this.location = new DirectedPoint2d(point.x, point.y, point.dirZ);
        this.line = new PolyLine2d(new double[] {0.0, 0.0}, new double[] {-w45, w45});
        this.relativeContour = new Polygon2d(PolyLine2d.concatenate(this.line, this.line.reverse()).getPointList());
        this.bounds = LaneBasedObjectData.super.getRelativeBounds();
        this.absoluteContour =
                new Polygon2d(0.0, OtsShape.toAbsoluteTransform(this.location).transform(this.relativeContour.iterator()));
        setValid();
    }

}
