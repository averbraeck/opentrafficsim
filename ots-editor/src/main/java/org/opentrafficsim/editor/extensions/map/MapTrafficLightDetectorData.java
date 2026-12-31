package org.opentrafficsim.editor.extensions.map;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.djunits.value.vdouble.scalar.Length;
import org.djutils.draw.bounds.Bounds2d;
import org.djutils.draw.line.PolyLine2d;
import org.djutils.draw.line.Polygon2d;
import org.djutils.draw.point.DirectedPoint2d;
import org.djutils.draw.point.Point2d;
import org.djutils.event.EventListener;
import org.djutils.event.reference.ReferenceType;
import org.opentrafficsim.animation.road.TrafficLightDetectorAnimation.TrafficLightDetectorData;
import org.opentrafficsim.base.geometry.FractionalProjectionHelper;
import org.opentrafficsim.base.geometry.OtsLine2d;
import org.opentrafficsim.base.geometry.OtsShape;
import org.opentrafficsim.editor.OtsEditor;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.editor.extensions.Adapters;
import org.opentrafficsim.editor.listeners.Subscriptions;
import org.opentrafficsim.road.network.Lane;
import org.opentrafficsim.road.network.factory.xml.utils.ParseUtil;
import org.opentrafficsim.road.network.object.detector.TrafficLightDetector;
import org.opentrafficsim.xml.bindings.types.LengthBeginEndType;
import org.opentrafficsim.xml.bindings.types.LengthBeginEndType.LengthBeginEnd;

/**
 * Traffic light detector data for editor.
 */
public class MapTrafficLightDetectorData extends MapData implements TrafficLightDetectorData
{

    /** Subscriptions. */
    private final Subscriptions subscriptions = new Subscriptions();

    /** Listener to all relevant events. */
    private final EventListener eventListener = (e) -> update();

    /** Link data listener. */
    private MapLinkData linkData;

    /** Location. */
    private DirectedPoint2d location;

    /** Absolute contour. */
    private Polygon2d absoluteContour;

    /** Relative contour. */
    private Polygon2d relativeContour;

    /** Relative contours. */
    private List<Polygon2d> relativeContours = new ArrayList<>();

    /** Bounds. */
    private Bounds2d bounds;

    /**
     * Constructor.
     * @param map map
     * @param node detector node
     * @param editor editor
     */
    public MapTrafficLightDetectorData(final EditorMap map, final XsdTreeNode node, final OtsEditor editor)
    {
        super(map, node, editor);
        this.subscriptions.add(Subscriptions.on(getNode(), XsdTreeNode.ATTRIBUTE_CHANGED, this.eventListener));
        XsdTreeNode trafficLight = node.getParent();
        if (trafficLight != null)
        {
            this.subscriptions.add(Subscriptions.on(trafficLight, XsdTreeNode.ATTRIBUTE_CHANGED, this.eventListener));
            XsdTreeNode trafficLights = trafficLight.getParent();
            if (trafficLights != null)
            {
                this.subscriptions.add(Subscriptions.on(trafficLights, XsdTreeNode.ATTRIBUTE_CHANGED, this.eventListener));
            }
        }
    }

    @Override
    public void destroy()
    {
        this.subscriptions.close();
        if (this.linkData != null)
        {
            this.linkData.removeListener(this.eventListener, MapLinkData.LAYOUT_REBUILT);
        }
        super.destroy();
    }

    @Override
    void update()
    {
        try
        {
            XsdTreeNode trafficLightNode = getNode().getParent();
            XsdTreeNode linkNode = trafficLightNode == null ? null : trafficLightNode.getParent().getParent();
            if (linkNode == null)
            {
                setInvalid();
                return;
            }
            Optional<MapData> linkDataOpt = getMap().getData(linkNode);
            if (!(linkDataOpt.orElse(null) instanceof MapLinkData linkDat))
            {
                setInvalid();
                return;
            }
            if (this.linkData != linkDat)
            {
                if (this.linkData != null)
                {
                    this.linkData.removeListener(this.eventListener, MapLinkData.LAYOUT_REBUILT);
                }
                this.linkData = linkDat;
                this.linkData.addListener(this.eventListener, MapLinkData.LAYOUT_REBUILT, ReferenceType.WEAK);
            }
            String laneId = trafficLightNode.getAttributeValue("Lane");
            Length distance = Adapters.parseOrNull(getEditor().getEval().get(), getNode().getAttributeValue("Distance"),
                    Length.class, this::setInvalid);
            Length lengthObj = Adapters.parseOrNull(getEditor().getEval().get(), getNode().getAttributeValue("Length"),
                    Length.class, this::setInvalid);
            if (laneId == null || distance == null || lengthObj == null)
            {
                setInvalid();
                return;
            }
            double length = lengthObj.si;
            if (distance.si < 0.0 || length <= 0.0)
            {
                setInvalid();
                return;
            }
            MapLaneData laneData = linkDat.getLaneData(laneId);
            if (laneData == null)
            {
                setInvalid();
                return;
            }
            double trafficLightPosition = getTrafficLightPosition(trafficLightNode, laneData);
            double end = trafficLightPosition - distance.si;
            List<LanePath> paths = new ArrayList<>();
            collectDetectorPaths(linkDat, laneData, end, length, new ArrayList<>(), end, paths);
            if (paths.isEmpty())
            {
                setInvalid();
                return;
            }
            List<Polygon2d> abs = new ArrayList<>();
            List<Polygon2d> rel = new ArrayList<>();
            for (LanePath p : paths)
            {
                OtsLine2d path = buildPath(p);
                TrafficLightDetector.Shape shape = TrafficLightDetector.buildShape(path);
                if (abs.isEmpty())
                {
                    this.location = shape.location();
                }
                abs.add(shape.absoluteContour());
                rel.add(new Polygon2d(0.0,
                        OtsShape.toRelativeTransform(this.location).transform(shape.absoluteContour().iterator())));
            }
            this.absoluteContour = abs.get(0);
            this.relativeContour = rel.get(0);
            this.relativeContours = List.copyOf(rel);
            double minX = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            for (Polygon2d c : this.relativeContours)
            {
                Bounds2d b = c.getAbsoluteBounds();
                minX = Math.min(minX, b.getMinX());
                maxX = Math.max(maxX, b.getMaxX());
                minY = Math.min(minY, b.getMinY());
                maxY = Math.max(maxY, b.getMaxY());
            }
            this.bounds = new Bounds2d(minX, maxX, minY, maxY);
            setValid();
        }
        catch (Exception ex)
        {
            setInvalid();
        }
    }

    /**
     * Get traffic light position from XML attributes.
     * @param trafficLightNode traffic light node
     * @param laneData lane data
     * @return traffic light position from XML attributes
     */
    private double getTrafficLightPosition(final XsdTreeNode trafficLightNode, final MapLaneData laneData)
    {
        // Compute deterministically from XML position attributes (avoid depending on traffic light data update order).
        XsdTreeNode positionNode = trafficLightNode;
        XsdTreeNode groupNode = trafficLightNode.getParent();
        if (groupNode != null && groupNode.hasAttribute("Position"))
        {
            positionNode = groupNode;
        }
        String pos = positionNode.getAttributeValue("Position");
        if (pos == null || pos.isEmpty())
        {
            return laneData.getCenterLine().getLength();
        }
        try
        {
            LengthBeginEnd lbe = LengthBeginEndType.valueOf(pos);
            MapLinkData link = findLinkData(laneData);
            if (positionNode == groupNode && link != null)
            {
                double linkLength = link.getCenterLine().getLength();
                Length positionFromStart = ParseUtil.parseLengthBeginEnd(lbe, Length.ofSI(linkLength));
                Point2d linkPoint = link.getCenterLine().getLocationExtended(positionFromStart.si);
                double f = laneData.getCenterLine() instanceof OtsLine2d ots
                        ? ots.projectFractionalAt(link.getStartDirection(), link.getEndDirection(), linkPoint.x, linkPoint.y,
                                FractionalProjectionHelper.FractionalFallback.ENDPOINT)
                        : laneData.getCenterLine().projectOrthogonalFractionalExtended(linkPoint);
                return Math.max(0.0, Math.min(laneData.getCenterLine().getLength(), f * laneData.getCenterLine().getLength()));
            }
            Length positionFromStart = ParseUtil.parseLengthBeginEnd(lbe, Length.ofSI(laneData.getCenterLine().getLength()));
            return Math.max(0.0, Math.min(laneData.getCenterLine().getLength(), positionFromStart.si));
        }
        catch (Exception ex)
        {
            return laneData.getCenterLine().getLength();
        }
    }

    /**
     * Recursively find all upstream lane paths that reflect the end-position and length of a detector, splitting at merging
     * lanes.
     * @param linkDat current link
     * @param laneData current lane
     * @param end end position relative to lane
     * @param remaining remaining length required
     * @param downstream downstream lanes encountered relative to current lane
     * @param endPosOnEndLane end position on most downstream lane
     * @param result resulting lane paths
     */
    private void collectDetectorPaths(final MapLinkData linkDat, final MapLaneData laneData, final double end,
            final double remaining, final List<MapLaneData> downstream, final double endPosOnEndLane,
            final List<LanePath> result)
    {
        if (downstream.isEmpty())
        {
            // laneData is the end lane.
            if (end < -1e-9)
            {
                List<MapLaneData> upstream = findUpstreamLanes(linkDat, laneData);
                for (MapLaneData upLane : upstream)
                {
                    MapLinkData upLink = findLinkData(upLane);
                    if (upLink == null)
                    {
                        continue;
                    }
                    double upLen = upLane.getCenterLine().getLength();
                    collectDetectorPaths(upLink, upLane, end + upLen, remaining, downstream, end + upLen, result);
                }
                return;
            }
            double laneLength = laneData.getCenterLine().getLength();
            double endClamped = Math.max(0.0, Math.min(end, laneLength));
            double start = endClamped - remaining;
            if (start >= -1e-9)
            {
                double a = Math.max(0.0, start);
                if (endClamped - a > 1e-6)
                {
                    result.add(makePath(laneData, a, laneData, endClamped, new ArrayList<>()));
                }
                return;
            }
            double remainingUpstream = -start; // remaining length to place on upstream lanes
            List<MapLaneData> upstream = findUpstreamLanes(linkDat, laneData);
            if (upstream.isEmpty())
            {
                if (endClamped > 1e-6)
                {
                    result.add(makePath(laneData, 0.0, laneData, endClamped, new ArrayList<>()));
                }
                return;
            }
            for (MapLaneData upLane : upstream)
            {
                MapLinkData upLink = findLinkData(upLane);
                if (upLink == null)
                {
                    continue;
                }
                List<MapLaneData> nextDown = new ArrayList<>();
                nextDown.add(laneData);
                collectDetectorPaths(upLink, upLane, upLane.getCenterLine().getLength(), remainingUpstream, nextDown,
                        endClamped, result);
            }
            return;
        }

        // laneData is an upstream candidate lane; detector end is on downstream.last() at endPosOnEndLane.
        double laneLength = laneData.getCenterLine().getLength();
        double start = laneLength - remaining;
        if (start >= -1e-9)
        {
            result.add(makePath(laneData, Math.max(0.0, start), downstream.get(downstream.size() - 1), endPosOnEndLane,
                    downstream));
            return;
        }
        double remainingUpstream = -start;
        List<MapLaneData> upstream = findUpstreamLanes(linkDat, laneData);
        if (upstream.isEmpty())
        {
            result.add(makePath(laneData, 0.0, downstream.get(downstream.size() - 1), endPosOnEndLane, downstream));
            return;
        }
        for (MapLaneData upLane : upstream)
        {
            MapLinkData upLink = findLinkData(upLane);
            if (upLink == null)
            {
                continue;
            }
            List<MapLaneData> nextDown = new ArrayList<>();
            nextDown.add(laneData);
            nextDown.addAll(downstream);
            collectDetectorPaths(upLink, upLane, upLane.getCenterLine().getLength(), remainingUpstream, nextDown,
                    endPosOnEndLane, result);
        }
    }

    /**
     * Find all upstream lanes of the current lane.
     * @param linkDat current link
     * @param laneData current lane
     * @return all upstream lanes of the current lane
     */
    private List<MapLaneData> findUpstreamLanes(final MapLinkData linkDat, final MapLaneData laneData)
    {
        List<MapLaneData> result = new ArrayList<>();
        if (linkDat == null)
        {
            return result;
        }
        Point2d start = laneData.getCenterLine().get(0);
        for (MapLinkData up : getUpstreamLinks(linkDat))
        {
            addUpstreamLanes(up, start, result);
        }
        return result;
    }

    /**
     * Add all connected upstream lanes within margin.
     * @param up upstream link
     * @param start start point of current lane
     * @param result list to which lanes are added
     */
    private static void addUpstreamLanes(final MapLinkData up, final Point2d start,
            final List<MapLaneData> result)
    {
        for (String id : up.getLaneIds())
        {
            MapLaneData cand = up.getLaneData(id);
            if (cand == null || result.contains(cand))
            {
                continue;
            }
            Point2d endPt = cand.getCenterLine().get(cand.getCenterLine().size() - 1);
            if (endPt.distance(start) <= Lane.MARGIN.si)
            {
                result.add(cand);
            }
        }
    }

    /**
     * Find link data of lane.
     * @param lane lane
     * @return link data of lane
     */
    private MapLinkData findLinkData(final MapLaneData lane)
    {
        final MapLinkData[] found = new MapLinkData[1];
        getMap().forEachMapData((data) ->
        {
            if (found[0] == null && data instanceof MapLinkData linkDat)
            {
                for (String id : linkDat.getLaneIds())
                {
                    if (linkDat.getLaneData(id) == lane)
                    {
                        found[0] = linkDat;
                        return;
                    }
                }
            }
        });
        return found[0];
    }

    /**
     * Get upstream links.
     * @param linkDat link
     * @return upstream links
     */
    private List<MapLinkData> getUpstreamLinks(final MapLinkData linkDat)
    {
        List<MapLinkData> result = new ArrayList<>();
        XsdTreeNode startNode = linkDat.getStartNode();
        if (startNode == null || startNode.getId() == null)
        {
            return result;
        }
        getMap().forEachMapData((data) ->
        {
            if (data instanceof MapLinkData other && other != linkDat)
            {
                XsdTreeNode endNode = other.getEndNode();
                if (endNode != null && startNode.getId().equals(endNode.getId()))
                {
                    result.add(other);
                }
            }
        });
        return result;
    }

    /**
     * Create a lane path of input.
     * @param laneA lane A
     * @param start start position
     * @param laneB lane B
     * @param end end position
     * @param downstream intermediate lanes
     * @return lane path
     */
    private static LanePath makePath(final MapLaneData laneA, final double start, final MapLaneData laneB, final double end,
            final List<MapLaneData> downstream)
    {
        if (downstream.isEmpty())
        {
            return new LanePath(laneA, start, laneB, end, List.of());
        }
        List<MapLaneData> chain = new ArrayList<>();
        chain.add(laneA);
        chain.addAll(downstream);
        MapLaneData endLane = chain.remove(chain.size() - 1);
        double endPos = end;
        // Avoid a zero-length segment on the end lane when detector ends exactly at lane boundary.
        while (endPos <= 1e-6 && !chain.isEmpty())
        {
            endLane = chain.remove(chain.size() - 1);
            endPos = endLane.getCenterLine().getLength();
        }
        List<MapLaneData> mids = chain.size() > 1 ? new ArrayList<>(chain.subList(1, chain.size())) : List.of();
        return new LanePath(laneA, start, endLane, endPos, mids);
    }

    /**
     * Builds centerline path of the detector.
     * @param lanePath lane path
     * @return centerline path of the detector
     */
    private static OtsLine2d buildPath(final LanePath lanePath)
    {
        List<Point2d> points = new ArrayList<>();
        if (lanePath.intermediates().isEmpty() && lanePath.laneA().equals(lanePath.laneB()))
        {
            addExtract(points, lanePath.laneA().getCenterLine(), lanePath.positionA(), lanePath.positionB());
        }
        else
        {
            addExtract(points, lanePath.laneA().getCenterLine(), lanePath.positionA(),
                    lanePath.laneA().getCenterLine().getLength());
            for (MapLaneData mid : lanePath.intermediates())
            {
                addLine(points, mid.getCenterLine());
            }
            addExtract(points, lanePath.laneB().getCenterLine(), 0.0, lanePath.positionB());
        }
        return new OtsLine2d(new PolyLine2d(0.0, points));
    }

    /**
     * Adds an extract of a line to the point list.
     * @param points point list
     * @param line line
     * @param start start position
     * @param end end position
     */
    private static void addExtract(final List<Point2d> points, final PolyLine2d line, final double start, final double end)
    {
        double len = Math.max(1e-9, line.getLength());
        double s = Math.max(0.0, Math.min(1.0, start / len));
        double e = Math.max(0.0, Math.min(1.0, end / len));
        if (e <= s + 1e-9)
        {
            return;
        }
        PolyLine2d part = line.extractFractional(s, e);
        addLine(points, part);
    }

    /**
     * Adds points of line to existing points, skipping (near) duplicates.
     * @param points point list
     * @param line line to add
     */
    private static void addLine(final List<Point2d> points, final PolyLine2d line)
    {
        for (Point2d p : line.getPointList())
        {
            if (points.isEmpty() || p.distance(points.get(points.size() - 1)) > 1e-6)
            {
                points.add(p);
            }
        }
    }

    @Override
    public DirectedPoint2d getLocation()
    {
        return this.location;
    }

    @Override
    public Bounds2d getAbsoluteBounds()
    {
        return this.bounds;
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
    public List<Polygon2d> getRelativeContours()
    {
        return this.relativeContours;
    }

    @Override
    public boolean contains(final double x, final double y)
    {
        Point2d p = OtsShape.toRelativeTransform(this.location).transform(new Point2d(x, y));
        for (Polygon2d c : this.relativeContours)
        {
            if (c.contains(p))
            {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean getOccupancy()
    {
        return false;
    }

    @Override
    public String getId()
    {
        return getNode().getId() == null ? "" : getNode().getId();
    }

    /**
     * Lane path.
     * @param laneA lane A
     * @param positionA position A
     * @param laneB lane B, may be equal to lane A
     * @param positionB position B
     * @param intermediates intermediate lanes, may be empty
     */
    private record LanePath(MapLaneData laneA, double positionA, MapLaneData laneB, double positionB,
            List<MapLaneData> intermediates)
    {
    }
}
