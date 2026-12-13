package org.opentrafficsim.editor.extensions.map;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

import org.djunits.value.vdouble.scalar.Angle;
import org.djunits.value.vdouble.scalar.Direction;
import org.djunits.value.vdouble.scalar.Length;
import org.djunits.value.vdouble.scalar.LinearDensity;
import org.djutils.draw.curve.Arc2d;
import org.djutils.draw.curve.Clothoid2d;
import org.djutils.draw.curve.OffsetCurve2d;
import org.djutils.draw.curve.Straight2d;
import org.djutils.draw.function.ContinuousPiecewiseLinearFunction;
import org.djutils.draw.line.PolyLine2d;
import org.djutils.draw.line.Polygon2d;
import org.djutils.draw.line.Ray2d;
import org.djutils.draw.point.DirectedPoint2d;
import org.djutils.draw.point.Point2d;
import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.EventListenerMap;
import org.djutils.event.EventProducer;
import org.djutils.event.EventType;
import org.djutils.event.reference.ReferenceType;
import org.djutils.math.AngleUtil;
import org.djutils.metadata.MetaData;
import org.djutils.metadata.ObjectDescriptor;
import org.opentrafficsim.animation.network.LinkAnimation.LinkData;
import org.opentrafficsim.animation.road.CrossSectionElementAnimation;
import org.opentrafficsim.animation.road.LaneAnimation;
import org.opentrafficsim.animation.road.PriorityAnimation;
import org.opentrafficsim.animation.road.StripeAnimation;
import org.opentrafficsim.base.OtsRuntimeException;
import org.opentrafficsim.base.StripeElement;
import org.opentrafficsim.base.StripeElement.StripeLateralSync;
import org.opentrafficsim.base.geometry.OtsGeometryUtil;
import org.opentrafficsim.base.geometry.OtsShape;
import org.opentrafficsim.core.geometry.BezierCubic2d;
import org.opentrafficsim.core.geometry.CurveFlattener;
import org.opentrafficsim.core.geometry.PolyLineCurve2d;
import org.opentrafficsim.editor.ChildNodeFinder;
import org.opentrafficsim.editor.Coalesced;
import org.opentrafficsim.editor.EdtQueue;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdPaths;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.XsdTreeNodeUtil;
import org.opentrafficsim.editor.extensions.Adapters;
import org.opentrafficsim.editor.listeners.CoupledNodeRef;
import org.opentrafficsim.editor.listeners.RebindableSubscriptions;
import org.opentrafficsim.editor.listeners.Subscriptions;
import org.opentrafficsim.road.network.CrossSectionGeometry;
import org.opentrafficsim.road.network.Lane;
import org.opentrafficsim.road.network.StripeData.StripePhaseSync;
import org.opentrafficsim.road.network.factory.xml.utils.RoadLayoutOffsets.CseData;
import org.opentrafficsim.xml.bindings.types.ArcDirectionType.ArcDirection;
import org.opentrafficsim.xml.generated.Link.Arc;
import org.opentrafficsim.xml.generated.Link.Bezier;
import org.opentrafficsim.xml.generated.Link.Clothoid;
import org.opentrafficsim.xml.generated.Link.PolyLine;

import nl.tudelft.simulation.dsol.animation.d2.Renderable2d;

/**
 * LinkData for the editor Map. This class will also listen to any changes that may affect the link shape, maintain the drawn
 * layout, and maintain the priority animation.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class MapLinkData extends MapData implements LinkData, EventListener, EventProducer
{

    /** Event when layout is rebuilt. */
    public static final EventType LAYOUT_REBUILT = new EventType("LAYOUTREBUILT", new MetaData("LAYOUT", "Layout is rebuilt.",
            new ObjectDescriptor("LinkData", "Map link data object.", MapLinkData.class)));

    /** Rebindable subscriptions for listeners whose source may change. */
    private final RebindableSubscriptions rebindableSubscriptions = new RebindableSubscriptions();

    /** Event listeners. */
    private final EventListenerMap eventListenerMap = new EventListenerMap();

    /** Listener to changes in shape. */
    private final ShapeListener shapeListener;

    /** String attribute. */
    private String id = "";

    /** Reference to the tree node of start. */
    private final CoupledNodeRef nodeStart =
            new CoupledNodeRef(getNode(), "NodeStart", "Node", getEval(), (node) -> setDirtyAndCheckValidity());

    /** Reference to the tree node of end. */
    private final CoupledNodeRef nodeEnd =
            new CoupledNodeRef(getNode(), "NodeEnd", "Node", getEval(), (node) -> setDirtyAndCheckValidity());

    /** Start direction. */
    private Direction directionStart = Direction.ZERO;

    /** End direction. */
    private Direction directionEnd = Direction.ZERO;

    /** Start offset. */
    private Length offsetStart;

    /** End offset. */
    private Length offsetEnd;

    /** Start point. */
    private Point2d pointStart;

    /** End point. */
    private Point2d pointEnd;

    /** Continuous design line. */
    private OffsetCurve2d designLine = null;

    /** Flattened design line. */
    private PolyLine2d flattenedDesignLine = null;

    /** Location. */
    private DirectedPoint2d location;

    /** Absolute contour. */
    private Polygon2d absoluteContour;

    /** Relative contour. */
    private Polygon2d relativeContour;

    /** Node describing the road layout. */
    private XsdTreeNode roadLayoutNode;

    /** Node linking defined road layout id. */
    private XsdTreeNode definedRoadLayoutNode;

    /** Listener to road layout, if locally defined. */
    private RoadLayoutListener roadLayoutListener;

    /** Set of drawable cross-section elements. */
    private Set<Renderable2d<?>> crossSectionElements = new LinkedHashSet<>();

    /** Lane data. */
    private Map<String, MapLaneData> laneData = new LinkedHashMap<>();

    /** Stripe data. */
    private Map<String, MapStripeData> stripeData = new LinkedHashMap<>();

    /** Cached downstream lane connection state per lane. */
    private final Map<MapLaneData, Boolean> hasNextLaneCache = new LinkedHashMap<>();

    /** Cached upstream lane connection state per lane. */
    private final Map<MapLaneData, Boolean> hasPrevLaneCache = new LinkedHashMap<>();

    /** Priority animation. */
    private PriorityAnimation priorityAnimation;

    /** Whether this is a connector. */
    private final boolean isConnector;

    /** Reference to the centroid node of this connector, if it is a connector. */
    private final CoupledNodeRef centroid =
            new CoupledNodeRef(getNode(), "Centroid", "Centroid", getEval(), (node) -> setDirtyAndCheckValidity());

    /** Reference to the regular node of this connector, if it is a connector. */
    private final CoupledNodeRef connectorNode =
            new CoupledNodeRef(getNode(), "Node", "Node", getEval(), (node) -> setDirtyAndCheckValidity());

    /** Whether link geometry is dirty. */
    private boolean dirtyGeometry = true;

    /** Whether layout is dirty. */
    private boolean dirtyLayout = true;

    /** Escape delayed execution when object was destroyed. */
    private volatile boolean destroyed = false;

    /** Schedules a rebuild of dirty geometry and layout. */
    private final Coalesced rebuild = new Coalesced(() ->
    {
        if (!this.destroyed && isValid())
        {
            checkDirtyGeometry();
        }
    });

    /**
     * Constructor.
     * @param map map.
     * @param linkNode node Ots.Network.Link.
     * @param editor editor.
     */
    public MapLinkData(final EditorMap map, final XsdTreeNode linkNode, final OtsEditor editor)
    {
        super(map, linkNode, editor);
        addSubscription(Subscriptions.on(map, EditorMap.ROADLAYOUT_AVAILABILITY_CHANGED, this));
        addSubscription(Subscriptions.on(map, EditorMap.NETWORK_FLATTENER_AVAILABILITY_CHANGED, this));
        addSubscription(this.rebindableSubscriptions);
        this.rebindableSubscriptions.addRebindable(
                RebindableSubscriptions.rebindable(() -> this.definedRoadLayoutNode, this, XsdTreeNode.VALUE_CHANGED));
        this.rebindableSubscriptions.addRebindable(
                RebindableSubscriptions.rebindable(this::getActiveRoadLayoutListener, this, SubtreeListener.CHANGE_EVENT));
        addSubscription(Subscriptions.created(getNode(), (node) -> XsdPaths.POLYLINE_COORDINATE.equals(node.getPathString()),
                this::addCoordinate));
        addSubscription(Subscriptions.removed(getNode(), (node) -> XsdPaths.POLYLINE_COORDINATE.equals(node.getPathString()),
                this::removeCoordinate));
        addSubscription(Subscriptions.created(getNode(),
                (n) -> XsdPaths.LANE_OVERRIDE.equals(n.getPathString()) || XsdPaths.STRIPE_OVERRIDE.equals(n.getPathString()),
                (n) -> addSubscription(Subscriptions.subtree(n, (e) -> update(), Subscriptions.NODE_EVENT_TYPES))));
        addSubscription(Subscriptions.node(linkNode, this, XsdTreeNode.ATTRIBUTE_CHANGED));
        this.nodeStart.listen(XsdTreeNode.ATTRIBUTE_CHANGED, this);
        this.nodeEnd.listen(XsdTreeNode.ATTRIBUTE_CHANGED, this);
        this.centroid.listen(XsdTreeNode.ATTRIBUTE_CHANGED, this);
        this.connectorNode.listen(XsdTreeNode.ATTRIBUTE_CHANGED, this);
        this.isConnector = "Connector".equals(linkNode.getNodeName());
        if (this.isConnector)
        {
            laterIfNotDestroyed(() ->
            {
                // the node references pick up late-arriving centroid and connector nodes themselves
                notify(new Event(XsdTreeNode.ATTRIBUTE_CHANGED, new Object[] {getNode(), "Id", null}));
                setDirtyAndCheckValidity();
            });
            this.shapeListener = null;
            return;
        }

        this.shapeListener = new ShapeListener(linkNode);

        // as RoadLayout is the default, a setOption() never triggers this (for Defined this is not required)
        laterIfNotDestroyed(() ->
        {
            if (linkNode.getChildCount() < 2)
            {
                return; // children not (yet) available, e.g. during replay/undo-redo
            }
            XsdTreeNode layout = linkNode.getChild(1);
            layout.removeListener(this, XsdTreeNode.OPTION_CHANGED);
            layout.addListener(this, XsdTreeNode.OPTION_CHANGED, ReferenceType.WEAK);
            if (layout.equals(layout.getOption()) || layout.getOption() != null)
            {
                XsdTreeNode selected = layout.getOption() == null ? layout : layout.getOption();
                notify(new Event(XsdTreeNode.OPTION_CHANGED, new Object[] {selected, selected, layout}));
            }
            getMap().updateLinkTypeColor(this);
            setDirtyAndCheckValidity();
        });
    }

    /**
     * Executes the runnable later on the Swing EDT, but only if at that time the object is not destroyed.
     * @param r runnable
     */
    private void laterIfNotDestroyed(final Runnable r)
    {
        EdtQueue.invokeLater(() ->
        {
            if (!this.destroyed)
            {
                r.run();
            }
        });
    }

    @Override
    public void destroy()
    {
        this.destroyed = true;
        super.destroy();
        removeAllListeners();
        for (Renderable2d<?> renderable : this.crossSectionElements)
        {
            getMap().removeAnimation(renderable);
        }
        this.crossSectionElements.clear();
        if (this.roadLayoutListener != null)
        {
            this.roadLayoutListener.destroy();
            this.roadLayoutListener = null;
        }
        if (this.definedRoadLayoutNode != null)
        {
            this.definedRoadLayoutNode = null;
        }
        if (this.shapeListener != null)
        {
            this.shapeListener.destroy();
        }
        if (this.priorityAnimation != null)
        {
            getMap().removeAnimation(this.priorityAnimation);
        }
        this.nodeStart.close();
        this.nodeEnd.close();
        this.centroid.close();
        this.connectorNode.close();
        this.roadLayoutNode = null;
        getMap().scheduleStripeSynchronization();
    }

    /**
     * Check for dirty geometry, and restore it if it is dirty.
     */
    private void checkDirtyGeometry()
    {
        if (this.dirtyGeometry)
        {
            buildDesignLine();
        }
        else if (this.dirtyLayout)
        {
            buildLayout();
        }
    }

    @Override
    public DirectedPoint2d getLocation()
    {
        checkDirtyGeometry();
        return this.location;
    }

    @Override
    public Polygon2d getAbsoluteContour()
    {
        checkDirtyGeometry();
        return this.absoluteContour;
    }

    @Override
    public Polygon2d getRelativeContour()
    {
        checkDirtyGeometry();
        return this.relativeContour;
    }

    @Override
    public String getId()
    {
        return this.id;
    }

    @Override
    public boolean isConnector()
    {
        return this.isConnector;
    }

    @Override
    public PolyLine2d getCenterLine()
    {
        checkDirtyGeometry();
        return this.flattenedDesignLine;
    }

    @Override
    public PolyLine2d getLine()
    {
        return OtsShape.transformLine(getCenterLine(), getLocation());
    }

    @Override
    public void notify(final Event event)
    {
        if (event.getType().equals(EditorMap.ROADLAYOUT_AVAILABILITY_CHANGED))
        {
            onRoadLayoutListenerChanged((XsdTreeNode) event.getContent());
            return;
        }
        if (event.getType().equals(EditorMap.NETWORK_FLATTENER_AVAILABILITY_CHANGED))
        {
            onNetworkFlattenerListenerChanged();
            return;
        }

        if (event.getType().equals(XsdTreeNode.OPTION_CHANGED))
        {
            Object[] content = (Object[]) event.getContent();
            XsdTreeNode selected = (XsdTreeNode) content[1];
            if (selected.getNodeName().equals("RoadLayout") || (selected.getNodeName().equals("xsd:sequence")
                    && selected.getChildCount() > 0 && selected.getChild(0).getNodeName().equals("DefinedLayout")))
            {
                // road layout
                if (this.roadLayoutListener != null)
                {
                    this.roadLayoutListener.destroy();
                    this.roadLayoutListener = null;
                }
                if (selected.getNodeName().equals("RoadLayout"))
                {
                    this.roadLayoutListener = new RoadLayoutListener(selected, getMap(), getEval());
                    this.roadLayoutNode = selected;
                    this.definedRoadLayoutNode = null;
                }
                else
                {
                    this.definedRoadLayoutNode = selected.getChild(0);
                    this.roadLayoutNode = this.definedRoadLayoutNode.getCoupledNodeValue().orElse(null);
                    this.roadLayoutListener = null;
                }
                this.rebindableSubscriptions.rebind();
            }
            setDirtyLayout();
            return;
        }
        else if (event.getType().equals(XsdTreeNode.VALUE_CHANGED))
        {
            // defined road layout value changed
            if (this.definedRoadLayoutNode != null && this.definedRoadLayoutNode.equals(((Object[]) event.getContent())[0]))
            {
                this.roadLayoutNode = this.definedRoadLayoutNode.getCoupledNodeValue().orElse(null);
                this.roadLayoutListener = null;
                this.rebindableSubscriptions.rebind();
                setDirtyLayout();
            }
            return;
        }
        else if (event.getType().equals(SubtreeListener.CHANGE_EVENT))
        {
            XsdTreeNode node = (XsdTreeNode) event.getContent();
            if (node.getNodeName().equals("RoadLayout") || node.getNodeName().equals("DefinedLayout"))
            {
                if (node.isIdentifiable() && this.definedRoadLayoutNode != null)
                {
                    // for if the id in the road layout has changed
                    this.roadLayoutNode = this.definedRoadLayoutNode.getCoupledNodeValue().orElse(null);
                }
                if (node.equals(this.roadLayoutNode) && node.reportInvalidId().isEmpty())
                {
                    setDirtyLayout();
                }
            }
            return;
        }

        // any attribute of the link node, or of either of the connected nodes
        Object[] content = (Object[]) event.getContent();
        XsdTreeNode node = (XsdTreeNode) content[0];
        String attribute = (String) content[1];
        String value = node.getAttributeValueOrDefault(attribute);

        if (node.equals(getNode()) && "Id".equals(attribute))
        {
            this.id = value == null ? "" : value;
            fireEvent(new Event(MAP_DATA_CHANGED, null));
            return;
        }
        else if (node.equals(getNode()) && "Type".equals(attribute))
        {
            getMap().updateLinkTypeColor(this);
            fireEvent(new Event(MAP_DATA_CHANGED, null));
            return;
        }
        else if ("OffsetStart".equals(attribute))
        {
            executeForAttribute((v) -> this.offsetStart = v, getNode(), attribute, Adapters.get(Length.class));
        }
        else if ("OffsetEnd".equals(attribute))
        {
            executeForAttribute((v) -> this.offsetEnd = v, getNode(), attribute, Adapters.get(Length.class));
        }
        else if (!"Coordinate".equals(attribute) && !"Direction".equals(attribute))
        {
            // Coordinate and Direction pertain to either of the nodes, to which this class also listens
            // Otherwise: other attribute, not important, do not build design line
            return;
        }
        setDirtyAndCheckValidity();
    }

    /**
     * Adds a coordinate node if it is part of this link.
     * @param node added coordinate node
     */
    private void addCoordinate(final XsdTreeNode node)
    {
        if (this.shapeListener != null && this.shapeListener.shapeNode != null
                && this.shapeListener.shapeNode.equals(node.getParent()))
        {
            this.shapeListener.coordinates.put(node,
                    Adapters.parseOrNull(getEval().get(), node.getValueOrDefault(), Point2d.class));
            setDirtyAndCheckValidity();
            node.addListener(this.shapeListener, XsdTreeNode.VALUE_CHANGED, ReferenceType.WEAK);
            node.addListener(this.shapeListener, XsdTreeNode.MOVED, ReferenceType.WEAK);
        }
    }

    /**
     * Removes a coordinate node if it is part of this link.
     * @param node removed coordinate node
     */
    private void removeCoordinate(final XsdTreeNode node)
    {
        if (this.shapeListener == null)
        {
            return;
        }
        // this.shapeListener.shapeNode.equals(node.getParent()) does not work as the parent is null after being removed
        // this.shapeListener.coordinates.containsKey() id. as the ordering is incomplete as the node is removed from the parent
        Iterator<XsdTreeNode> it = this.shapeListener.coordinates.keySet().iterator();
        while (it.hasNext())
        {
            XsdTreeNode key = it.next();
            if (node.equals(key))
            {
                it.remove();
                setDirtyAndCheckValidity();
                node.removeListener(this.shapeListener, XsdTreeNode.VALUE_CHANGED);
                node.removeListener(this.shapeListener, XsdTreeNode.MOVED);
                return;
            }
        }
    }

    /**
     * Sets the link as dirty and checks validity. A rebuild is scheduled so that geometry and layout are also updated when the
     * link itself is not drawn, for example to update lanes and stripes after a change in the link shape.
     */
    private void setDirtyAndCheckValidity()
    {
        if (!this.isConnector && this.shapeListener == null)
        {
            // Called re-entrantly while the shape listener is still being constructed. The constructor schedules a validity
            // check after construction, when the shape listener is available.
            return;
        }
        this.dirtyGeometry = true;
        this.rebuild.request();

        // Connector
        if (this.isConnector)
        {
            XsdTreeNode centroidNode = this.centroid.get().orElse(null);
            XsdTreeNode connector = this.connectorNode.get().orElse(null);
            if (centroidNode == null || connector == null)
            {
                setInvalidAndNotifyOnChange();
                return;
            }
            executeForAttribute((v) -> this.pointStart = v, centroidNode, "Coordinate", Adapters.get(Point2d.class));
            executeForAttribute((v) -> this.pointEnd = v, connector, "Coordinate", Adapters.get(Point2d.class));
            if (this.pointStart == null || this.pointEnd == null)
            {
                setInvalidAndNotifyOnChange();
                return;
            }
            setValid();
            return;
        }

        // Node
        XsdTreeNode startNode = this.nodeStart.get().orElse(null);
        XsdTreeNode endNode = this.nodeEnd.get().orElse(null);
        if (startNode == null || endNode == null || startNode.equals(endNode) || this.shapeListener == null
                || this.shapeListener.shapeNode == null)
        {
            setInvalidAndNotifyOnChange();
            return;
        }
        executeForAttribute((v) -> this.pointStart = v, startNode, "Coordinate", Adapters.get(Point2d.class));
        executeForAttribute((v) -> this.directionStart = v, startNode, "Direction", Adapters.get(Direction.class));
        executeForAttribute((v) -> this.pointEnd = v, endNode, "Coordinate", Adapters.get(Point2d.class));
        executeForAttribute((v) -> this.directionEnd = v, endNode, "Direction", Adapters.get(Direction.class));
        if (this.pointStart == null || this.pointEnd == null)
        {
            setInvalidAndNotifyOnChange();
            return;
        }

        setValid();
    }

    /**
     * Set as invalid and notify when the status changes.
     */
    private void setInvalidAndNotifyOnChange()
    {
        boolean wasValid = isValid();
        setInvalid();
        if (wasValid)
        {
            getMap().notifyLinkGeometryChanged(getNode());
        }
    }

    /**
     * Set only the layout as dirty.
     */
    private void setDirtyLayout()
    {
        this.dirtyLayout = true;
        this.rebuild.request();
        fireEvent(new Event(MAP_DATA_CHANGED, null));
    }

    /**
     * Builds the design line.
     */
    private void buildDesignLine()
    {
        // TODO: move this to a parallel process?

        XsdTreeNode linkNode = getNode();
        if (linkNode.getParent() == null || !linkNode.isActive()
                || (this.isConnector && (this.centroid.get().isEmpty() || this.connectorNode.get().isEmpty()))
                || (!this.isConnector && (this.nodeStart.get().isEmpty() || this.nodeEnd.get().isEmpty()
                        || this.shapeListener == null || this.shapeListener.shapeNode == null)))
        {
            this.dirtyGeometry = false;
            this.dirtyLayout = false;
            return;
        }

        if (this.pointStart == null || this.pointEnd == null)
        {
            return;
        }

        // Connector
        if (this.isConnector)
        {
            DirectedPoint2d fromPoint = new DirectedPoint2d(this.pointStart, this.pointStart.directionTo(this.pointEnd));
            this.designLine = new Straight2d(fromPoint, this.pointStart.distance(this.pointEnd));
            setGeometry();
            return;
        }

        // Node
        DirectedPoint2d fromPoint = getOffsetStartPoint();
        DirectedPoint2d toPoint = getOffsetEndPoint();

        // Geometry
        this.designLine = this.shapeListener.getContiuousLine(fromPoint, toPoint);
        if (this.designLine == null)
        {
            this.designLine = new Straight2d(fromPoint, fromPoint.distance(toPoint));
        }
        setGeometry();
        if (this.priorityAnimation != null)
        {
            getMap().removeAnimation(this.priorityAnimation);
        }
        this.priorityAnimation = new PriorityAnimation(new MapPriorityData(this), getMap().getContextualized());
        buildLayout();
        getMap().notifyLinkGeometryChanged(getNode());
    }

    /**
     * Returns the offset start point.
     * @return offset start point
     */
    public DirectedPoint2d getOffsetStartPoint()
    {
        return getOffsetPoint(this.pointStart, this.directionStart, this.offsetStart);
    }

    /**
     * Returns the offset end point.
     * @return offset end point
     */
    public DirectedPoint2d getOffsetEndPoint()
    {
        return getOffsetPoint(this.pointEnd, this.directionEnd, this.offsetEnd);
    }

    /**
     * Returns the offset end point.
     * @param point original point
     * @param dir point direction
     * @param offset offset
     * @return offset point
     */
    private DirectedPoint2d getOffsetPoint(final Point2d point, final Direction dir, final Length offset)
    {
        double dirStart = dir == null ? 0.0 : dir.si;
        DirectedPoint2d fromPoint = new DirectedPoint2d(point, dirStart);
        if (offset != null)
        {
            fromPoint = OtsGeometryUtil.offsetPoint(fromPoint, offset.si);
        }
        return fromPoint;
    }

    /**
     * Based on the design line, sets the flattened line, location, absolute contour and relative contour.
     */
    private void setGeometry()
    {
        if (this.isConnector)
        {
            this.flattenedDesignLine = new PolyLine2d(this.pointStart, this.pointEnd);
        }
        else
        {
            this.flattenedDesignLine = this.designLine.toPolyLine(this.shapeListener.getFlattener());
        }
        DirectedPoint2d point = this.flattenedDesignLine.getLocationFractionExtended(0.5);
        this.location = new DirectedPoint2d(point.x, point.y, point.dirZ);
        this.absoluteContour =
                new Polygon2d(PolyLine2d.concatenate(this.flattenedDesignLine, this.flattenedDesignLine.reverse()).iterator());
        this.relativeContour =
                new Polygon2d(0.0, OtsShape.toRelativeTransform(this.location).transform(this.absoluteContour.iterator()));
        this.dirtyGeometry = false;
    }

    /**
     * Returns the road layout listener to listen to, which is the listener owned by this link if the road layout is locally
     * defined, or the listener of the map level road layout in use. The subscription to the map level listener is rebound
     * whenever the road layout in use changes, for example when a defined road layout is created or when its value changes.
     * @return road layout listener, or {@code null} if the road layout is not available (yet)
     */
    private RoadLayoutListener getActiveRoadLayoutListener()
    {
        if (this.roadLayoutListener != null)
        {
            return this.roadLayoutListener;
        }
        if (this.roadLayoutNode == null)
        {
            return null;
        }
        return getMap().getRoadLayoutListener(this.roadLayoutNode);
    }

    /**
     * Rebinds road-layout subscriptions when availability of a defined layout listener changed in the map.
     * @param node defined road-layout node whose listener availability changed
     */
    void onRoadLayoutListenerChanged(final XsdTreeNode node)
    {
        if (this.roadLayoutListener == null && this.roadLayoutNode != null && this.roadLayoutNode.equals(node))
        {
            this.rebindableSubscriptions.rebind();
            setDirtyLayout();
        }
    }

    /**
     * Rebinds network-level flattener subscriptions when map-level flattener listener availability changed.
     */
    void onNetworkFlattenerListenerChanged()
    {
        if (this.shapeListener != null)
        {
            this.shapeListener.onNetworkFlattenerListenerChanged();
        }
    }

    /**
     * Builds all animation objects for stripes, lanes, shoulders, and their center lines and id's.
     */
    private void buildLayout()
    {
        if (this.designLine == null)
        {
            return;
        }
        for (Renderable2d<?> renderable : this.crossSectionElements)
        {
            getMap().removeAnimation(renderable);
        }
        for (MapStripeData value : this.stripeData.values())
        {
            getMap().getSynchronizableStripes().remove(value);
        }
        Map<XsdTreeNode, CseData> cseDataMap = null;
        if (this.roadLayoutNode != null)
        {
            RoadLayoutListener listener = getActiveRoadLayoutListener();
            if (listener == null)
            {
                // layout is not available (yet);
                return;
            }
            cseDataMap = listener.getData();
        }
        this.crossSectionElements.clear();
        this.laneData.clear();
        this.stripeData.clear();
        if (cseDataMap != null)
        {
            MiddleOffset middleOffset = new MiddleOffset();
            Map<String, XsdTreeNode> stripeOverrides = new LinkedHashMap<>();
            if (new ChildNodeFinder(getNode()).hasActiveChild("DefinedLayout"))
            {
                for (XsdTreeNode child : getNode().getChildren())
                {
                    if (child.getNodeName().equals("xsd:sequence"))
                    {
                        for (XsdTreeNode override : child.getChildren())
                        {
                            if (override.getNodeName().equals("StripeOverride") && override.isActive())
                            {
                                executeForNonNullAttribute((v) -> stripeOverrides.put(v, override), override, "Stripe",
                                        Adapters.get(String.class));
                            }
                        }
                    }
                }
            }

            for (Entry<XsdTreeNode, CseData> entry : cseDataMap.entrySet())
            {
                XsdTreeNode node = entry.getKey();
                CseData cseData = entry.getValue();
                ContinuousPiecewiseLinearFunction offsetFunc = ContinuousPiecewiseLinearFunction.of(0.0,
                        cseData.centerOffsetStart.si, 1.0, cseData.centerOffsetEnd.si);
                if (node.getNodeName().equals("Stripe"))
                {
                    StripeAnimation stripe = createStripe(node, offsetFunc, middleOffset, stripeOverrides);
                    if (stripe == null)
                    {
                        continue;
                    }
                    this.crossSectionElements.add(stripe);
                }
                else
                {
                    ContinuousPiecewiseLinearFunction widthFunc =
                            ContinuousPiecewiseLinearFunction.of(0.0, cseData.widthStart.si, 1.0, cseData.widthEnd.si);
                    CrossSectionGeometry geometry =
                            CrossSectionGeometry.of(this.designLine, this.shapeListener.getFlattener(), offsetFunc, widthFunc);
                    if (node.getNodeName().equals("Lane"))
                    {
                        MapLaneData mapLaneData = new MapLaneData(node.getId(), getNode(), geometry, this);
                        LaneAnimation lane =
                                new LaneAnimation(mapLaneData, getMap().getContextualized(), Color.GRAY.brighter());
                        this.crossSectionElements.add(lane);
                        this.laneData.put(node.getId(), mapLaneData);
                    }
                    else if (node.getNodeName().equals("Shoulder"))
                    {
                        CrossSectionElementAnimation<?> shoulder = new CrossSectionElementAnimation<>(
                                new MapShoulderData(getNode(), geometry), getMap().getContextualized(), Color.DARK_GRAY);
                        this.crossSectionElements.add(shoulder);
                    }
                    else if (node.getNodeName().equals("NoTrafficLane"))
                    {
                        CrossSectionElementAnimation<?> noTrafficLane = new CrossSectionElementAnimation<>(
                                new MapCrossSectionData(getNode(), geometry), getMap().getContextualized(), Color.DARK_GRAY);
                        this.crossSectionElements.add(noTrafficLane);
                    }
                    else
                    {
                        throw new OtsRuntimeException(
                                "Element " + node.getNodeName() + " is not a supported cross-section element.");
                    }
                }
            }
        }
        getMap().scheduleStripeSynchronization();
        getMap().scheduleLaneConnectionCacheClear();
        this.dirtyLayout = false;
        fireEvent(LAYOUT_REBUILT, this);
        getMap().update();
    }

    /**
     * Creates stripe animation from stripe node.
     * @param node node Stripe within road layout
     * @param offsetFunc offset function
     * @param middleOffset middle offset to add stripe offsets to
     * @param stripeOverrides stripe overrides
     * @return stripe animation, {@code null} if something was not valid
     */
    private StripeAnimation createStripe(final XsdTreeNode node, final ContinuousPiecewiseLinearFunction offsetFunc,
            final MiddleOffset middleOffset, final Map<String, XsdTreeNode> stripeOverrides)
    {
        StripePhaseSync phaseSync = StripePhaseSync.NONE;
        Length dashOffset = Length.ZERO;
        StripeLateralSync lateralSync = StripeLateralSync.LINK;
        List<XsdTreeNode> elementNodes;

        XsdTreeNode overrideNode = stripeOverrides.get(node.getId());
        XsdTreeNode overrideDataNode = null;
        XsdTreeNode stripeDataNode;
        XsdTreeNode definedOverride =
                overrideNode == null ? null : XsdTreeNodeUtil.findActiveChild(overrideNode, "DefinedStripe");
        if (definedOverride != null)
        {
            // override with defined stripe; take that stripe definition completely
            stripeDataNode = definedOverride.getCoupledNodeValue().orElse(null);
            if (stripeDataNode == null)
            {
                return null;
            }
        }
        else
        {
            if (overrideNode != null)
            {
                overrideDataNode = XsdTreeNodeUtil.findActiveChild(overrideNode, "Custom");
            }
            stripeDataNode = MapStripeDefinitionUtil.resolveStripeNode(node, getEval().get());
            if (stripeDataNode == null)
            {
                return null;
            }
        }
        StripeDefinition stripeDat =
                MapStripeDefinitionUtil.collectStripeData(stripeDataNode, overrideDataNode, getEval().get());
        phaseSync = stripeDat.phaseSync();
        dashOffset = stripeDat.dashOffset();
        lateralSync = stripeDat.lateralSync();
        elementNodes = stripeDat.elementNodes();

        List<StripeElement> elements =
                MapStripeDefinitionUtil.createStripeElements(elementNodes, getEval().get(), this::setInvalid);
        Length width = Length.ZERO;
        for (StripeElement element : elements)
        {
            width = width.plus(element.width());
        }
        ContinuousPiecewiseLinearFunction widthFunc = ContinuousPiecewiseLinearFunction.of(0.0, width.si, 1.0, width.si);
        CrossSectionGeometry geometry =
                CrossSectionGeometry.of(this.designLine, this.shapeListener.getFlattener(), offsetFunc, widthFunc);
        middleOffset.addStartOffset(geometry.offset().get(0.0));
        middleOffset.addEndOffset(geometry.offset().get(1.0));
        MapStripeData data = new MapStripeData(dashOffset, getNode(), geometry, elements, lateralSync, this.flattenedDesignLine,
                middleOffset, this.directionStart, this.directionEnd);
        getMap().getSynchronizableStripes().put(data, new SynchronizableMapStripe(this, data, phaseSync));
        this.stripeData.put(node.getId(), data);
        return new StripeAnimation(data, getMap().getContextualized());
    }

    /**
     * Returns the stripes.
     * @return stripes
     */
    protected Collection<MapStripeData> getStripeData()
    {
        return this.stripeData.values();
    }

    @Override
    public EventListenerMap getEventListenerMap()
    {
        return this.eventListenerMap;
    }

    @Override
    public void update()
    {
        if (getNode().isActive())
        {
            this.id = getNode().getId() == null ? "" : getNode().getId();
            XsdTreeNode node = getNode();
            if (node != null && node.getPathString().equals(XsdPaths.LINK)) // Connectors have no offsets
            {
                var lengthAdapter = Adapters.get(Length.class);
                executeForAttribute((v) -> this.offsetStart = v, node, "OffsetStart", lengthAdapter);
                executeForAttribute((v) -> this.offsetEnd = v, node, "OffsetEnd", lengthAdapter);
            }
            if (this.shapeListener != null)
            {
                this.shapeListener.updateShape();
            }
            setDirtyAndCheckValidity();
        }
    }

    /**
     * Returns the editor lane data for the lane of given id.
     * @param laneId id.
     * @return editor lane data for the lane of given id.
     */
    public MapLaneData getLaneData(final String laneId)
    {
        return this.laneData.get(laneId);
    }

    /**
     * Returns whether the lane has a downstream lane on another link.
     * @param lane lane
     * @return whether the lane has a downstream lane on another link
     */
    public boolean hasNextLane(final MapLaneData lane)
    {
        return this.hasNextLaneCache.computeIfAbsent(lane, this::computeHasNextLane);
    }

    /**
     * Returns whether the lane has an upstream lane on another link.
     * @param lane lane
     * @return whether the lane has an upstream lane on another link
     */
    public boolean hasPrevLane(final MapLaneData lane)
    {
        return this.hasPrevLaneCache.computeIfAbsent(lane, this::computeHasPrevLane);
    }

    /**
     * Computes whether the lane has a downstream lane on another link.
     * @param lane lane
     * @return whether the lane has a downstream lane on another link
     */
    private boolean computeHasNextLane(final MapLaneData lane)
    {
        XsdTreeNode endNode = getEndNode();
        XsdTreeNode networkNode = getMap().getNetworkNode();
        if (endNode == null || networkNode == null)
        {
            return false;
        }
        PolyLine2d centerLine = lane.getCenterLine();
        if (centerLine == null || centerLine.size() < 1)
        {
            return false;
        }
        Point2d ownEnd = centerLine.getLast();
        for (XsdTreeNode child : networkNode.getChildren())
        {
            if (!XsdPaths.LINK.equals(child.getPathString()))
            {
                continue;
            }
            MapData data = getMap().getData(child).orElse(null);
            if (!(data instanceof MapLinkData other) || other == this)
            {
                continue;
            }
            if (endNode.equals(other.getStartNode()) && hasConnectingLane(other, ownEnd, true))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Computes whether the lane has an upstream lane on another link.
     * @param lane lane
     * @return whether the lane has an upstream lane on another link
     */
    private boolean computeHasPrevLane(final MapLaneData lane)
    {
        XsdTreeNode startNode = getStartNode();
        XsdTreeNode networkNode = getMap().getNetworkNode();
        if (startNode == null || networkNode == null)
        {
            return false;
        }
        PolyLine2d centerLine = lane.getCenterLine();
        if (centerLine == null || centerLine.size() < 1)
        {
            return false;
        }
        Point2d ownStart = centerLine.getFirst();
        for (XsdTreeNode child : networkNode.getChildren())
        {
            if (!XsdPaths.LINK.equals(child.getPathString()))
            {
                continue;
            }
            MapData data = getMap().getData(child).orElse(null);
            if (!(data instanceof MapLinkData other) || other == this)
            {
                continue;
            }
            if (startNode.equals(other.getEndNode()) && hasConnectingLane(other, ownStart, false))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns whether any lane or shoulder on the given link connects to the given point within {@link Lane#MARGIN}.
     * @param other other link data
     * @param point own endpoint
     * @param next looking for next lane (otherwise prev)
     * @return whether any lane or shoulder on the given link connects to the given point
     */
    private boolean hasConnectingLane(final MapLinkData other, final Point2d point, final boolean next)
    {
        for (Renderable2d<?> element : other.crossSectionElements)
        {
            Object source = element.getSource();
            if (!(source instanceof MapLaneData) && !(source instanceof MapShoulderData))
            {
                continue;
            }
            PolyLine2d otherCenterLine = ((MapCrossSectionData) source).getCenterLine();
            if (otherCenterLine == null || otherCenterLine.size() < 1)
            {
                continue;
            }
            double jump = next ? otherCenterLine.getFirst().distance(point) : otherCenterLine.getLast().distance(point);
            if (jump < Lane.MARGIN.si)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Clears cached lane connection information.
     */
    public void clearLaneConnectionCache()
    {
        this.hasNextLaneCache.clear();
        this.hasPrevLaneCache.clear();
    }

    /**
     * Returns the design line.
     * @return design line
     */
    public OffsetCurve2d getDesignLine()
    {
        checkDirtyGeometry();
        return this.designLine;
    }

    /**
     * Returns the design line for a temporarily overridden offset at one of the link ends. A {@code null} offset is treated as
     * zero, consistent with the regular design line construction.
     * @param startOffset offset to use at start
     * @param endOffset offset to use at end
     * @return virtual design line, or {@code null} if it cannot be determined
     */
    public OffsetCurve2d getVirtualDesignLine(final Length startOffset, final Length endOffset)
    {
        if (!hasShapeNode())
        {
            // connector, or shape temporarily unavailable while removed
            return null;
        }
        DirectedPoint2d fromPoint = getOffsetPoint(this.pointStart, this.directionStart, startOffset);
        DirectedPoint2d toPoint = getOffsetPoint(this.pointEnd, this.directionEnd, endOffset);
        return this.shapeListener.getContiuousLine(fromPoint, toPoint);
    }

    /**
     * Returns whether the link has a Straight shape. Connectors have no shape child and return {@code false}.
     * @return whether the link has a Straight shape
     */
    public boolean isStraight()
    {
        return hasShapeNode() && this.shapeListener.shapeNode.getNodeName().equals("Straight");
    }

    /**
     * Returns whether the link has a Arc shape. Connectors have no shape child and return {@code false}.
     * @return whether the link has a Arc shape
     */
    public boolean isArc()
    {
        return hasShapeNode() && this.shapeListener.shapeNode.getNodeName().equals("Arc");
    }

    /**
     * Returns whether the link has the given shape.
     * @param clazz class of generated class of XML tag
     * @return whether the link has the given shape
     */
    private boolean isShape(final Class<?> clazz)
    {
        return hasShapeNode() && this.shapeListener.shapeNode.getNodeName().equals(clazz.getSimpleName());
    }

    // Bezier methods

    /**
     * Returns whether the link has a Bezier shape. Connectors have no shape child and return {@code false}.
     * @return whether the link has a Bezier shape
     */
    public boolean isBezier()
    {
        return isShape(Bezier.class);
    }

    /**
     * Returns the shape value of the Bezier. Connectors have no shape child and return the default value.
     * @return the shape value of the Bezier, or 1.0 when no Bezier shape is present
     */
    public double getBezierShape()
    {
        return !hasShapeNode() || this.shapeListener.shape == null ? 1.0 : this.shapeListener.shape;
    }

    /**
     * Returns whether the Bezier is weighted. Connectors have no Bezier shape and return {@code false}.
     * @return whether the Bezier is weighted
     */
    public boolean isWeightedBezier()
    {
        return hasShapeNode() && Boolean.TRUE.equals(this.shapeListener.weighted);
    }

    // Polyline methods

    /**
     * Returns whether the link has a polyline shape. Connectors have no shape child and return {@code false}.
     * @return whether the link has a polyline shape
     */
    public boolean isPolyLine()
    {
        return isShape(PolyLine.class);
    }

    /**
     * Returns a safe copy of the polyline coordinates, mapped from XSD node to point. Connectors have no shape child and return
     * an empty map.
     * @return a safe copy of the polyline coordinates, or an empty map when no shape child is present
     */
    public NavigableMap<XsdTreeNode, Point2d> getPolyLineCoordinates()
    {
        return hasShapeNode() ? new TreeMap<>(this.shapeListener.coordinates) : new TreeMap<>();
    }

    // Clothoid methods

    /**
     * Returns whether the link has a clothoid shape. Connectors have no shape child and return {@code false}.
     * @return whether the link has a clothoid shape
     */
    public boolean isClothoid()
    {
        return isShape(Clothoid.class);
    }

    /**
     * Returns the start curvature from the clothoid. Connectors have no clothoid shape and return {@code null}.
     * @return start curvature from the clothoid, or {@code null} when no clothoid is present
     */
    public LinearDensity getClothoidStartCurvature()
    {
        if (hasShapeNode() && this.designLine instanceof Clothoid2d)
        {
            return LinearDensity.ofSI(((Clothoid2d) this.designLine).getStartCurvature());
        }
        return null;
    }

    /**
     * Returns the end curvature from the clothoid. Connectors have no clothoid shape and return {@code null}.
     * @return end curvature from the clothoid, or {@code null} when no clothoid is present
     */
    public LinearDensity getClothoidEndCurvature()
    {
        if (hasShapeNode() && this.designLine instanceof Clothoid2d)
        {
            return LinearDensity.ofSI(((Clothoid2d) this.designLine).getEndCurvature());
        }
        return null;
    }

    /**
     * Returns the length from the clothoid. Connectors have no clothoid shape and return {@code null}.
     * @return length from the clothoid, or {@code null} when no clothoid is present
     */
    public Length getClothoidLength()
    {
        if (hasShapeNode() && this.designLine instanceof Clothoid2d)
        {
            return Length.ofSI(((Clothoid2d) this.designLine).getLength());
        }
        return null;
    }

    /**
     * Returns the A value from the clothoid. Connectors have no clothoid shape and return {@code null}.
     * @return A value from the clothoid, or {@code null} when no clothoid is present
     */
    public Length getClothoidA()
    {
        if (hasShapeNode() && this.designLine instanceof Clothoid2d)
        {
            return Length.ofSI(((Clothoid2d) this.designLine).getA());
        }
        return null;
    }

    /**
     * Returns whether the shape was applied as a Clothoid, an Arc, or as a Straight, depending on start and end position and
     * direction. Connectors have no Clothoid shape and return {@code null}.
     * @return "Clothoid", "Arc" or "Straight", or {@code null} when no Clothoid shape is present
     */
    public String getClothoidAppliedShape()
    {
        if (hasShapeNode() && this.designLine instanceof Clothoid2d)
        {
            return ((Clothoid2d) this.designLine).getAppliedShape();
        }
        return null;
    }

    // MapAligner interaction

    /**
     * Returns whether this LinkData has a Link shape node. Connectors do not have shape child nodes.
     * @return whether a Link shape node is available
     */
    public boolean hasShapeNode()
    {
        return !this.isConnector && this.shapeListener != null && this.shapeListener.shapeNode != null;
    }

    /**
     * Returns shape node.
     * @return shape node
     */
    public XsdTreeNode getShapeNode()
    {
        return this.shapeListener == null ? null : this.shapeListener.shapeNode;
    }

    /**
     * Returns start node.
     * @return start node
     */
    public XsdTreeNode getStartNode()
    {
        return this.nodeStart.get().orElse(null);
    }

    /**
     * Returns end node.
     * @return end node
     */
    public XsdTreeNode getEndNode()
    {
        return this.nodeEnd.get().orElse(null);
    }

    /**
     * Returns start point.
     * @return start point
     */
    public Point2d getStartPoint()
    {
        return this.pointStart;
    }

    /**
     * Returns end point.
     * @return end point
     */
    public Point2d getEndPoint()
    {
        return this.pointEnd;
    }

    /**
     * Returns start direction.
     * @return start direction
     */
    public Direction getStartDirection()
    {
        return this.directionStart;
    }

    /**
     * Returns end direction.
     * @return end direction
     */
    public Direction getEndDirection()
    {
        return this.directionEnd;
    }

    /**
     * Returns start offset.
     * @return start offset
     */
    public Length getStartOffset()
    {
        return this.offsetStart;
    }

    /**
     * Returns end offset.
     * @return end offset
     */
    public Length getEndOffset()
    {
        return this.offsetEnd;
    }

    @Override
    public String toString()
    {
        return (this.isConnector ? "Connector " : "Link ") + this.id;
    }

    /**
     * Listener to events that affect the shape. This class can also deliver the resulting line.
     * @author Wouter Schakel
     */
    private final class ShapeListener implements EventListener
    {
        /** Threshold to consider input to be a trivial straight or circle arc. The value is 1/10th of a degree. */
        private static final double ANGLE_TOLERANCE = 2.0 * Math.PI / 3600.0;

        /** Link node. */
        private final XsdTreeNode linkNode;

        /** Node of the shape. */
        private XsdTreeNode shapeNode;

        /** Subscriptions to the shape, its availability, and the current shape node. */
        private final RebindableSubscriptions shapeSubscriptions = new RebindableSubscriptions();

        /** Coalesced refresh of the shape node. */
        private final Coalesced shapeRefresh = new Coalesced(() ->
        {
            if (!MapLinkData.this.destroyed)
            {
                refreshShapeNode();
            }
        });

        /** Listener to flattener, if locally defined. */
        private FlattenerListener localFattenerListener;

        /** Rebindable subscriptions for local/network flattener dependencies. */
        private final RebindableSubscriptions flattenerSubscriptions = new RebindableSubscriptions();

        /** Bezier shape. */
        private Double shape;

        /** Bezier weighted or not. */
        private Boolean weighted;

        /** Clothoid start curvature. */
        private LinearDensity startCurvature;

        /** Clothoid end curvature. */
        private LinearDensity endCurvature;

        /** Clothoid length. */
        private Length length;

        /** Clothoid a-value. */
        private Length a;

        /** Arc radius. */
        private Length radius;

        /** Arc direction. */
        private ArcDirection direction;

        /** Polyline coordinates. */
        private NavigableMap<XsdTreeNode, Point2d> coordinates = new TreeMap<>(new Comparator<>()
        {
            @Override
            public int compare(final XsdTreeNode o1, final XsdTreeNode o2)
            {
                List<XsdTreeNode> list = ShapeListener.this.shapeNode.getChildren();
                return Integer.compare(list.indexOf(o1), list.indexOf(o2));
            }
        });

        /**
         * Constructor.
         * @param link link node
         */
        ShapeListener(final XsdTreeNode link)
        {
            this.linkNode = link;
            this.shapeNode = findShapeNode();
            this.shapeSubscriptions.add(Subscriptions.subtree(link, this, XsdTreeNode.OPTION_CHANGED));
            this.shapeSubscriptions.add(Subscriptions.created(link, this::isShapeNode, (node) ->
            {
                this.shapeNode = node;
                this.shapeRefresh.request();
            }));
            this.shapeSubscriptions.addRebindable(RebindableSubscriptions.rebindableSubtree(() -> this.shapeNode,
                    (event) -> updateShape(), Subscriptions.NODE_EVENT_TYPES));
            this.shapeSubscriptions.rebind();
            this.shapeSubscriptions.add(Subscriptions.removed(link, this::isCurrentShapeNode, (node) ->
            {
                this.shapeNode = null;
                this.shapeSubscriptions.rebind();
                updateShape();
                this.shapeRefresh.request();
            }));
            this.flattenerSubscriptions.addRebindable(RebindableSubscriptions.rebindable(() -> this.localFattenerListener,
                    (event) -> setDirtyAndCheckValidity(), SubtreeListener.CHANGE_EVENT));
            this.flattenerSubscriptions.addRebindable(RebindableSubscriptions.rebindable(this::networkFlattenerSource,
                    (event) -> setDirtyAndCheckValidity(), SubtreeListener.CHANGE_EVENT));
            updateLocalFlattenerListener();
            laterIfNotDestroyed(this::updateShape);
        }

        /**
         * Returns the shape node of the link. The shape node may not be present yet when a link is restored during undo, as
         * child nodes are restored separately.
         * @return shape node, or {@code null} if not present
         */
        private XsdTreeNode findShapeNode()
        {
            for (XsdTreeNode child : this.linkNode.getChildren())
            {
                if (child.isActive() && EditorMap.LINK_SHAPES.contains(child.getNodeName()))
                {
                    return child;
                }
            }
            return null;
        }

        /**
         * Returns whether the node is the selected shape node of the link.
         * @param node node
         * @return whether the node is the selected shape node of the link
         */
        private boolean isShapeNode(final XsdTreeNode node)
        {
            return node.getParent() != null && node.getParent().equals(this.linkNode)
                    && EditorMap.LINK_SHAPES.contains(node.getNodeName()) && this.linkNode.getChildren().contains(node);
        }

        /**
         * Returns whether the node is the current shape node.
         * @param node node
         * @return whether the node is the current shape node
         */
        private boolean isCurrentShapeNode(final XsdTreeNode node)
        {
            return node.equals(this.shapeNode);
        }

        @Override
        public void notify(final Event event)
        {
            if (event.getType().equals(XsdTreeNode.OPTION_CHANGED))
            {
                XsdTreeNode node = (XsdTreeNode) ((Object[]) event.getContent())[1];
                if (isShapeSelectionChange(node))
                {
                    // Use the new shape immediately so that consumers see the same shape as the tree. Content-dependent
                    // work is refreshed later, as during a copy the new shape node does not have its content yet.
                    this.shapeNode = node;
                    this.shapeRefresh.request();
                }
                else if (node != null && this.shapeNode != null && node.getParent() != null
                        && node.getParent().equals(this.shapeNode))
                {
                    // clothoid option changed; subtree subscription already observes option values
                    laterIfNotDestroyed(this::updateShape);
                }
                setDirtyAndCheckValidity();
            }
            else if (event.getType().equals(XsdTreeNode.ACTIVATION_CHANGED))
            {
                // flattener node
                updateLocalFlattenerListener();
            }
        }

        /**
         * Returns whether an option-changed event indicates that the active link shape changed.
         * @param selected selected option node
         * @return whether the active link shape changed
         */
        private boolean isShapeSelectionChange(final XsdTreeNode selected)
        {
            return selected != null && selected.getParent() != null && selected.getParent().equals(this.linkNode)
                    && EditorMap.LINK_SHAPES.contains(selected.getNodeName()) && !selected.equals(this.shapeNode);
        }

        /**
         * Refreshes the shape node from the link node. This is required when the shape choice is replaced, for example when a
         * link is duplicated.
         */
        private void refreshShapeNode()
        {
            XsdTreeNode node = findShapeNode();
            if (node == null)
            {
                return;
            }
            this.shapeNode = node;
            this.shapeSubscriptions.rebind();
            updateLocalFlattenerListener();
            updateShape();
        }

        /**
         * Returns the flattener to use, which is either a flattener defined at link level, or at network level. When the link
         * does not define a flattener itself, the network level flattener of the editor map is referred to, and changes to that
         * flattener are listened to.
         * @return Flattener, flattener to use.
         */
        private CurveFlattener getFlattener()
        {
            if (this.localFattenerListener != null)
            {
                CurveFlattener flattener = this.localFattenerListener.getData();
                if (flattener != null)
                {
                    return flattener; // otherwise not valid, return network level flattener
                }
            }
            return getMap().getNetworkFlattener();
        }

        /**
         * Updates listener to the local flattener.
         */
        private void updateLocalFlattenerListener()
        {
            if (this.localFattenerListener != null)
            {
                this.localFattenerListener.destroy();
                this.localFattenerListener = null;
            }
            if (this.shapeNode != null && (this.shapeNode.getNodeName().equals(Clothoid.class.getSimpleName())
                    || this.shapeNode.getNodeName().equals(Arc.class.getSimpleName())
                    || this.shapeNode.getNodeName().equals(Bezier.class.getSimpleName())))
            {
                this.localFattenerListener = new FlattenerListener(this.shapeNode.getFirstChild("Flattener"), getEval());
            }
            this.flattenerSubscriptions.rebind();
            setDirtyAndCheckValidity();
        }

        /**
         * Returns the network-level flattener listener only when no local flattener is defined.
         * @return network-level flattener listener, or {@code null} when local flattener is active
         */
        private FlattenerListener networkFlattenerSource()
        {
            return this.localFattenerListener == null || this.localFattenerListener.getData() == null
                    ? getMap().getNetworkFlattenerListener() : null;
        }

        /**
         * Rebinds network-level flattener subscription after map-level listener availability changed.
         */
        private void onNetworkFlattenerListenerChanged()
        {
            this.flattenerSubscriptions.rebind();
            if (this.localFattenerListener == null || this.localFattenerListener.getData() == null)
            {
                setDirtyAndCheckValidity();
            }
        }

        /**
         * Destroy shape listener.
         */
        public void destroy()
        {
            this.shapeSubscriptions.close();
            for (XsdTreeNode coordinateNode : new ArrayList<>(this.coordinates.keySet()))
            {
                coordinateNode.removeListener(this, XsdTreeNode.VALUE_CHANGED);
                coordinateNode.removeListener(this, XsdTreeNode.MOVED);
            }
            this.coordinates.clear();
            if (this.localFattenerListener != null)
            {
                this.localFattenerListener.destroy();
                this.localFattenerListener = null;
            }
            this.flattenerSubscriptions.close();
        }

        /**
         * Update the line, clearing all fields, and setting any already available attributes (as the shape node was previously
         * selected and edited).
         */
        private void updateShape()
        {
            this.shape = null;
            this.weighted = null;
            this.startCurvature = null;
            this.endCurvature = null;
            this.length = null;
            this.a = null;
            this.radius = null;
            this.direction = null;
            this.coordinates.clear();
            if (this.shapeNode == null)
            {
                return;
            }
            switch (this.shapeNode.getNodeName())
            {
                case "Straight":
                    setDirtyAndCheckValidity();
                    break;
                case "PolyLine":
                    for (XsdTreeNode child : this.shapeNode.getChildren())
                    {
                        try
                        {
                            this.coordinates.put(child,
                                    Adapters.parseOrNull(getEval().get(), child.getValueOrDefault(), Point2d.class));
                        }
                        catch (Exception ex)
                        {
                            Adapters.parseOrNull(getEval().get(), child.getValueOrDefault(), Point2d.class);
                            throw new OtsRuntimeException(
                                    "Expression adapter could not unmarshal value for polyline coordinate.");
                        }
                    }
                    setDirtyAndCheckValidity();
                    break;
                case "Bezier":
                    setAttribute("Shape");
                    setAttribute("Weighted");
                    setDirtyAndCheckValidity();
                    break;
                case "Clothoid":
                    if (this.shapeNode.getChildCount() > 0 && this.shapeNode.getChild(0).getChildCount() > 0)
                    {
                        // child is an xsd:sequence, take children from that
                        for (int childIndex = 0; childIndex < this.shapeNode.getChild(0).getChildCount(); childIndex++)
                        {
                            XsdTreeNode child = this.shapeNode.getChild(0).getChild(childIndex);
                            try
                            {
                                switch (child.getNodeName())
                                {
                                    case "StartCurvature":
                                        this.startCurvature = Adapters.parseOrNull(getEval().get(), child.getValueOrDefault(),
                                                LinearDensity.class);
                                        break;
                                    case "EndCurvature":
                                        this.endCurvature = Adapters.parseOrNull(getEval().get(), child.getValueOrDefault(),
                                                LinearDensity.class);
                                        break;
                                    case "Length":
                                        this.length =
                                                Adapters.parseOrNull(getEval().get(), child.getValueOrDefault(), Length.class);
                                        break;
                                    case "A":
                                        this.a = Adapters.parseOrNull(getEval().get(), child.getValueOrDefault(), Length.class);
                                        break;
                                    case "Interpolated":
                                        this.startCurvature = null;
                                        this.endCurvature = null;
                                        this.length = null;
                                        this.a = null;
                                        break;
                                    default:
                                        throw new OtsRuntimeException(
                                                "Clothoid child " + child.getNodeName() + " not supported.");
                                }
                            }
                            catch (Exception ex)
                            {
                                throw new OtsRuntimeException("Expression adapter could not unmarshal value for Clothoid child "
                                        + child.getNodeName());
                            }
                        }
                    }
                    setDirtyAndCheckValidity();
                    break;
                case "Arc":
                    setAttribute("Radius");
                    setAttribute("Direction");
                    setDirtyAndCheckValidity();
                    break;
                case "xsd:choice":
                    // inactive node, will be invalid
                    setDirtyAndCheckValidity();
                    break;
                default:
                    throw new OtsRuntimeException(
                            "Drawing of shape node " + this.shapeNode.getNodeName() + " is not supported.");
            }
        }

        /**
         * Set the given attribute from the shape node.
         * @param attribute attribute name.
         */
        private void setAttribute(final String attribute)
        {
            if (!this.shapeNode.reportInvalidAttributeValue(this.shapeNode.getAttributeIndexByName(attribute)).isEmpty())
            {
                // invalid value, do nothing
                return;
            }
            switch (attribute)
            {
                case "Shape":
                    this.shape = Adapters.parseOrNull(getEval().get(), this.shapeNode.getAttributeValueOrDefault(attribute),
                            Adapters.DOUBLE_POSITIVE_ADAPTER);
                    break;
                case "Weighted":
                    this.weighted = Adapters.parseOrNull(getEval().get(), this.shapeNode.getAttributeValueOrDefault(attribute),
                            Boolean.class);
                    break;
                case "Length":
                    this.length = Adapters.parseOrNull(getEval().get(), this.shapeNode.getAttributeValueOrDefault(attribute),
                            Length.class);
                    break;
                case "Radius":
                    this.radius = Adapters.parseOrNull(getEval().get(), this.shapeNode.getAttributeValueOrDefault(attribute),
                            Length.class);
                    break;
                case "Direction":
                    this.direction = Adapters.parseOrNull(getEval().get(), this.shapeNode.getAttributeValueOrDefault(attribute),
                            ArcDirection.class);
                    break;
                default:
                    // an attribute was changed that does not change the shape
            }
        }

        /**
         * Returns the continuous line.
         * @param fromPoint possibly offset start point.
         * @param toPoint possibly offset end point.
         * @return line from the shape and attributes.
         */
        public OffsetCurve2d getContiuousLine(final DirectedPoint2d fromPoint, final DirectedPoint2d toPoint)
        {
            switch (this.shapeNode.getNodeName())
            {
                case "Straight":
                    return new Straight2d(fromPoint, fromPoint.distance(toPoint));
                case "PolyLine":
                    List<Point2d> list = new ArrayList<>();
                    list.add(fromPoint);
                    for (Point2d value : this.coordinates.values())
                    {
                        list.add(value);
                    }
                    list.add(toPoint);
                    if (list.contains(null))
                    {
                        if (list.size() == 3)
                        {
                            // one coordinate tree node with empty or invalid coordinate value, allow map to show 1 draggable
                            list.remove(1);
                        }
                        else
                        {
                            return null;
                        }
                    }
                    PolyLine2d line = new PolyLine2d(0.0, list);
                    return new PolyLineCurve2d(line, line.getLocationFraction(0.0).dirZ, line.getLocationFraction(1.0).dirZ);
                case "Bezier":
                    // similar to how Clothoid fixes this
                    double[] phiBezier = phi(fromPoint, toPoint);
                    if (Math.abs(phiBezier[0]) < ANGLE_TOLERANCE && Math.abs(phiBezier[1]) < ANGLE_TOLERANCE)
                    {
                        return new Straight2d(fromPoint, fromPoint.distance(toPoint));
                    }
                    return new BezierCubic2d(new Ray2d(fromPoint), new Ray2d(toPoint), this.shape == null ? 1.0 : this.shape,
                            this.weighted == null ? false : this.weighted);
                case "Clothoid":
                    if (this.shapeNode.getChildCount() == 0 || this.shapeNode.getChild(0).getChildCount() == 0
                            || this.shapeNode.getChild(0).getChild(0).getNodeName().equals("Interpolated"))
                    {
                        return new Clothoid2d(fromPoint, toPoint);
                    }
                    else if (this.shapeNode.getChild(0).getChild(0).getNodeName().equals("Length"))
                    {
                        if (this.length == null || this.startCurvature == null || this.endCurvature == null
                                || this.startCurvature.si == this.endCurvature.si)
                        {
                            return null;
                        }
                        return Clothoid2d.withLength(fromPoint, this.length.si, this.startCurvature.si, this.endCurvature.si);
                    }
                    else
                    {
                        if (this.a == null || this.startCurvature == null || this.endCurvature == null
                                || this.startCurvature.si == this.endCurvature.si)
                        {
                            return null;
                        }
                        return new Clothoid2d(fromPoint, this.a.si, this.startCurvature.si, this.endCurvature.si);
                    }
                case "Arc":
                    if (this.direction == null || this.radius == null)
                    {
                        return null;
                    }
                    boolean left = this.direction.equals(ArcDirection.LEFT);
                    double endHeading = toPoint.dirZ;
                    while (left && endHeading < fromPoint.dirZ)
                    {
                        endHeading += 2.0 * Math.PI;
                    }
                    while (!left && endHeading > fromPoint.dirZ)
                    {
                        endHeading -= 2.0 * Math.PI;
                    }
                    Angle angle = Angle.ofSI(
                            AngleUtil.normalizeAroundPi(left ? endHeading - fromPoint.dirZ : fromPoint.dirZ - endHeading));
                    if (Math.abs(angle.si) < ANGLE_TOLERANCE)
                    {
                        return new Straight2d(fromPoint, fromPoint.distance(toPoint));
                    }
                    return new Arc2d(fromPoint, this.radius.si, left, angle.si);
                default:
                    throw new OtsRuntimeException(
                            "Drawing of shape node " + this.shapeNode.getNodeName() + " is not supported.");
            }
        }

        /**
         * Compute angles between end point directions and the line connecting them.
         * @param fromPoint from point
         * @param toPoint to point
         * @return angles between end point directions and the line connecting them
         */
        private static double[] phi(final DirectedPoint2d fromPoint, final DirectedPoint2d toPoint)
        {
            // similar to how Clothoid fixes this
            double dx = toPoint.x - fromPoint.x;
            double dy = toPoint.y - fromPoint.y;
            double d = Math.atan2(dy, dx); // angle of line through start and end points
            double phi1 = AngleUtil.normalizeAroundZero(d - fromPoint.dirZ);
            double phi2 = AngleUtil.normalizeAroundZero(toPoint.dirZ - d);
            return new double[] {phi1, phi2};
        }
    }

}
