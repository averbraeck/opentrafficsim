package org.opentrafficsim.road.network.object.detector;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.djunits.value.vdouble.scalar.Length;
import org.djutils.draw.bounds.Bounds2d;
import org.djutils.draw.line.PolyLine2d;
import org.djutils.draw.line.Polygon2d;
import org.djutils.draw.point.DirectedPoint2d;
import org.djutils.draw.point.Point2d;
import org.djutils.event.Event;
import org.djutils.event.EventListener;
import org.djutils.event.EventType;
import org.djutils.event.LocalEventProducer;
import org.djutils.exceptions.Throw;
import org.djutils.metadata.MetaData;
import org.djutils.metadata.ObjectDescriptor;
import org.opentrafficsim.base.OtsRuntimeException;
import org.opentrafficsim.base.geometry.OtsLine2d;
import org.opentrafficsim.base.geometry.OtsShape;
import org.opentrafficsim.base.logger.Logger;
import org.opentrafficsim.core.dsol.OtsSimulatorInterface;
import org.opentrafficsim.core.gtu.RelativePosition.Type;
import org.opentrafficsim.core.network.Network;
import org.opentrafficsim.core.network.NetworkException;
import org.opentrafficsim.core.object.Detector;
import org.opentrafficsim.core.object.DetectorType;
import org.opentrafficsim.road.gtu.LaneBasedGtu;
import org.opentrafficsim.road.network.Lane;

/**
 * This traffic light reports whether any GTUs are within its area. The area is two sub-sections on one or two lanes. This
 * traffic does <b>not</b> report the total number of GTUs within the area; only whether that number is zero or non-zero. This
 * class does not derive from {@code Detector} as it concerns an area, not a cross-section. All sides of the 2 areas are managed
 * by 4 {@code Detector}s to capture GTU longitudinal movement, and by listening to events to capture lane changes, vehicle
 * generation, and vehicle destruction.
 * <p>
 * Copyright (c) 2013-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Alexander Verbraeck
 * @author Peter Knoppers
 * @author Wouter Schakel
 */
public class TrafficLightDetector extends LocalEventProducer implements EventListener, Detector
{
    /** Id of this TrafficLightDetector. */
    private final String id;

    /** Unique id for network. */
    private final String uniqueId;

    /** The detector that detects when a GTU enters the detector area at point A. */
    private final StartEndDetector entryA;

    /** The detector that detects when a GTU exits the detector area at point B. */
    private final StartEndDetector exitB;

    /** GTUs detected by the entrance detectors, but not yet removed by the exit detectors. */
    private final Map<LaneBasedGtu, Integer> currentGTUs = new LinkedHashMap<>();

    /** The lanes that the detector (partly) covers. */
    private final Set<Lane> lanes = new LinkedHashSet<>();

    /** The OTS network. */
    private final Network network;

    /** Type. */
    private final DetectorType type;

    /** Center location. */
    private final DirectedPoint2d location;

    /** Geometry of the detector. */
    private final Polygon2d absoluteContour;

    /** Relative contour. */
    private final Polygon2d relativeContour;

    /**
     * The <b>timed</b> event type for pub/sub indicating the triggering of the entry of a NonDirectionalOccupancyDetector. <br>
     * Payload: Object[] {String detectorId}
     */
    public static final EventType TRAFFIC_LIGHT_DETECTOR_TRIGGER_ENTRY_EVENT =
            new EventType("TRAFFICLIGHTDETECTOR.TRIGGER.ENTRY",
                    new MetaData("Traffic light detector entty", "Traffic light detector was entered",
                            new ObjectDescriptor("Detector id", "Traffic light detector id", String.class)));

    /**
     * The <b>timed</b> event type for pub/sub indicating the triggering of the exit of an NonDirectionalOccupancyDetector. <br>
     * Payload: Object[] {String detectorId}
     */
    public static final EventType TRAFFIC_LIGHT_DETECTOR_TRIGGER_EXIT_EVENT = new EventType("TRAFFICLIGHTDETECTOR.TRIGGER.EXIT",
            new MetaData("Traffic light detector exit", "Traffic light detector was exited",
                    new ObjectDescriptor("Detector id", "Traffic light detector id", String.class)));

    /**
     * Construct a new traffic light detector.<br>
     * TODO Possibly provide the GtuTypes that trigger the detector as an argument for the constructor
     * @param id id of this detector
     * @param laneA the lane of the A detection point of this traffic light detector
     * @param positionA the position of the A detection point of this traffic light detector
     * @param laneB the lane of the B detection point of this traffic light detector
     * @param positionB the position of the B detection point of this traffic light detector
     * @param intermediateLanes list of intermediate lanes
     * @param entryPosition the position on the GTUs that trigger the entry events
     * @param exitPosition the position on the GTUs that trigger the exit events
     * @param detectorType detector type, may be {@code null} meaning all GTU types.
     * @throws NetworkException when the network is inconsistent.
     */
    @SuppressWarnings("checkstyle:parameternumber")
    public TrafficLightDetector(final String id, final Lane laneA, final Length positionA, final Lane laneB,
            final Length positionB, final List<Lane> intermediateLanes, final Type entryPosition, final Type exitPosition,
            final DetectorType detectorType) throws NetworkException
    {
        Throw.whenNull(id, "id may not be null");
        this.id = id;
        this.uniqueId = UUID.randomUUID().toString() + "_" + id;
        this.type = detectorType;
        this.entryA = new StartEndDetector(id + ".entryA", laneA, positionA, entryPosition, detectorType);
        this.exitB = new StartEndDetector(id + ".exitB", laneB, positionB, exitPosition, detectorType);
        // Set up detection of GTUs that enter or leave the detector laterally or appear due to a generator or disappear due to
        // a sink
        this.lanes.add(laneA);
        this.network = laneA.getLink().getNetwork();
        if (null != intermediateLanes)
        {
            this.lanes.addAll(intermediateLanes);
        }
        this.lanes.add(laneB);
        for (Lane lane : this.lanes)
        {
            lane.addListener(this, Lane.GTU_ADD_EVENT);
            lane.addListener(this, Lane.GTU_REMOVE_EVENT);
        }
        Shape shape = buildShape(laneA, positionA, laneB, positionB, intermediateLanes);
        this.location = shape.location();
        this.absoluteContour = shape.absoluteContour();
        this.relativeContour =
                new Polygon2d(0.0, OtsShape.toRelativeTransform(this.location).transform(this.absoluteContour.iterator()));
        this.network.addObject(this);
    }

    /**
     * Build detector shape.
     * @param laneA start lane
     * @param positionA start position
     * @param laneB end lane
     * @param positionB end position
     * @param intermediateLanes intermediate lanes
     * @return shape
     * @throws NetworkException when points are invalid
     */
    private static Shape buildShape(final Lane laneA, final Length positionA, final Lane laneB, final Length positionB,
            final List<Lane> intermediateLanes) throws NetworkException
    {
        try
        {
            return buildShape(buildPath(laneA, positionA, laneB, positionB, intermediateLanes));
        }
        catch (IndexOutOfBoundsException exception)
        {
            throw new NetworkException("Points A and B may be the same.", exception);
        }
    }

    /**
     * Build detector path.
     * @param laneA start lane
     * @param positionA start position
     * @param laneB end lane
     * @param positionB end position
     * @param intermediateLanes intermediate lanes
     * @return path
     */
    private static OtsLine2d buildPath(final Lane laneA, final Length positionA, final Lane laneB, final Length positionB,
            final List<Lane> intermediateLanes)
    {
        if (laneA.equals(laneB))
        {
            return laneA.getCenterLine().extract(positionA, positionB);
        }
        List<Point2d> pathPoints = new ArrayList<>();
        pathPoints.addAll(laneA.getCenterLine().extract(positionA, laneA.getLength()).getPointList());
        if (intermediateLanes != null)
        {
            for (Lane intermediateLane : intermediateLanes)
            {
                pathPoints.addAll(intermediateLane.getCenterLine().getPointList());
            }
        }
        pathPoints.addAll(laneB.getCenterLine().extract(Length.ZERO, positionB).getPointList());
        return new OtsLine2d(new PolyLine2d(0.0, pathPoints));
    }

    /**
     * Build detector contour from a center path.
     * @param path center path
     * @return shape
     */
    public static Shape buildShape(final OtsLine2d path)
    {
        OtsLine2d left = path.offsetLine(0.5);
        OtsLine2d right = path.offsetLine(-0.5);
        DirectedPoint2d point = path.getLocationFraction(0.5);
        DirectedPoint2d location = new DirectedPoint2d(point.x, point.y, 0.0);
        List<Point2d> geometryPoints = new ArrayList<>();
        geometryPoints.add(new Point2d(right.get(0).x, right.get(0).y));
        for (Point2d p : left.getPointList())
        {
            geometryPoints.add(new Point2d(p.x, p.y));
        }
        for (Point2d p : right.reverse().getPointList())
        {
            geometryPoints.add(new Point2d(p.x, p.y));
        }
        Polygon2d absoluteContour = new Polygon2d(0.0, geometryPoints);
        return new Shape(location, absoluteContour);
    }

    /**
     * Shape.
     * @param location location
     * @param absoluteContour absolute contour
     */
    public record Shape(DirectedPoint2d location, Polygon2d absoluteContour)
    {
    }

    /**
     * Add a GTU to the set.
     * @param gtu the GTU that must be added
     */
    protected final void addGtu(final LaneBasedGtu gtu)
    {
        int size = this.currentGTUs.size();
        this.currentGTUs.merge(gtu, 1, (old, add) -> old + add);
        if (size == 0 && this.currentGTUs.size() > 0)
        {
            fireTimedEvent(TrafficLightDetector.TRAFFIC_LIGHT_DETECTOR_TRIGGER_ENTRY_EVENT, new Object[] {getId()},
                    getSimulator().getSimulatorTime());
        }
    }

    /**
     * Remove a GTU from the set.
     * @param gtu the GTU that must be removed
     */
    protected final void removeGtu(final LaneBasedGtu gtu)
    {
        int size = this.currentGTUs.size();
        if (this.currentGTUs.merge(gtu, -1, (old, add) -> old + add) == 0)
        {
            this.currentGTUs.remove(gtu);
        }
        if (size > 0 && this.currentGTUs.size() == 0)
        {
            fireTimedEvent(TrafficLightDetector.TRAFFIC_LIGHT_DETECTOR_TRIGGER_EXIT_EVENT, new Object[] {getId()},
                    getSimulator().getSimulatorTime());
        }
    }

    @Override
    public final void notify(final Event event)
    {
        String gtuId = (String) ((Object[]) event.getContent())[0];
        LaneBasedGtu gtu = (LaneBasedGtu) this.network.getGTU(gtuId).orElseThrow(() -> new OtsRuntimeException(
                "GTU " + gtuId + " triggers event on TrafficLightDetector but is not in the network."));
        if (Lane.GTU_REMOVE_EVENT.equals(event.getType()))
        {
            if (!this.currentGTUs.containsKey(gtu))
            {
                return; // GTU is not currently detected; nothing to do
            }
            removeGtu(gtu);
        }
        else if (Lane.GTU_ADD_EVENT.equals(event.getType()))
        {
            if (this.currentGTUs.containsKey(gtu))
            {
                return; // GTU is already detected; nothing to do
            }
            if (this.type != null && !this.type.isCompatible(gtu.getType()))
            {
                return;
            }
            // Determine whether the GTU is in our range
            // If the detector covers only (part of) one lane, this must have triggered this event, check position on it
            if (this.lanes.size() == 1)
            {
                Lane lane = this.lanes.iterator().next();
                Length frontPos = gtu.getPosition(lane, gtu.getRelativePosition(this.entryA.getPositionType()));
                Length rearPos = gtu.getPosition(lane, gtu.getRelativePosition(this.exitB.getPositionType()));
                if (frontPos.gt(this.entryA.getLongitudinalPosition()) && rearPos.lt(this.exitB.getLongitudinalPosition()))
                {
                    addGtu(gtu);
                }
                return;
            }

            Lane lane = null;
            String laneId = (String) ((Object[]) event.getContent())[2];
            String linkId = (String) ((Object[]) event.getContent())[3];
            for (Lane detectorLane : this.lanes)
            {
                if (detectorLane.getId().equals(laneId) && detectorLane.getLink().getId().equals(linkId))
                {
                    lane = detectorLane;
                }
            }

            // If the triggering lane neither contains A nor B, it is an intermediate lane, so the GTU is on the detector
            if (!this.entryA.getLane().equals(lane) && !this.exitB.getLane().equals(lane))
            {
                addGtu(gtu);
                return;
            }

            // If triggering lane contains A, detector is triggered if front is beyond A (remainder of lane is all detector)
            if (this.entryA.getLane().equals(lane))
            {
                Length frontPos =
                        gtu.getPosition(this.entryA.getLane(), gtu.getRelativePosition(this.entryA.getPositionType()));
                if (frontPos.gt(this.entryA.getLongitudinalPosition()))
                {
                    addGtu(gtu);
                }
                return;
            }

            // If triggering lane contains B, detector is triggered if the rear is before B (before on lane is all detector)
            if (this.exitB.getLane().equals(lane))
            {
                Length rearPos = gtu.getPosition(this.exitB.getLane(), gtu.getRelativePosition(this.exitB.getPositionType()));
                if (rearPos.lt(this.exitB.getLongitudinalPosition()))
                {
                    addGtu(gtu);
                }
                return;
            }

            throw new OtsRuntimeException("Traffic light detector was notified that "
                    + "a GTU was added to a lane, but could not figure out what to do with it.");
        }
        else
        {
            Logger.ots().error("Unexpected event: {}", event);
        }
    }

    /**
     * Returns the relative position type of the vehicle (e.g., FRONT, BACK) that triggers the detector.
     * @return the relative position type of the vehicle (e.g., FRONT, BACK) that triggers the detector.
     */
    public final Type getPositionTypeEntry()
    {
        return this.entryA.getPositionType();
    }

    /**
     * Returns the relative position type of the vehicle (e.g., FRONT, BACK) that triggers the detector.
     * @return the relative position type of the vehicle (e.g., FRONT, BACK) that triggers the detector.
     */
    public final Type getPositionTypeExit()
    {
        return this.exitB.getPositionType();
    }

    /**
     * Return the A position of this NonDirectionalOccupancyDetector.
     * @return the lane and position on the lane where GTU entry is detected
     */
    public final Length getLanePositionA()
    {
        return this.entryA.getLongitudinalPosition();
    }

    /**
     * Return the B position of this NonDirectionalOccupancyDetector.
     * @return the lane and position on the lane where GTU exit is detected
     */
    public final Length getLanePositionB()
    {
        return this.exitB.getLongitudinalPosition();
    }

    /**
     * One of our start/end detectors has triggered.
     * @param detector the detector that was triggered
     * @param gtu the gtu that triggered the flank detector
     */
    public final void signalDetection(final StartEndDetector detector, final LaneBasedGtu gtu)
    {
        if (this.entryA.equals(detector))// || this.entryB == detector)
        {
            addGtu(gtu);
        }
        else if (this.exitB.equals(detector))// || this.exitA == detector)
        {
            removeGtu(gtu);
        }
    }

    /**
     * Returns the id.
     * @return The id of the detector.
     */
    @Override
    public final String getId()
    {
        return this.id;
    }

    /**
     * Returns the simulator.
     * @return The simulator.
     */
    public final OtsSimulatorInterface getSimulator()
    {
        return this.entryA.getSimulator();
    }

    @Override
    public final DirectedPoint2d getLocation()
    {
        return this.location;
    }

    @Override
    public final Bounds2d getRelativeBounds()
    {
        return this.relativeContour.getAbsoluteBounds();
    }

    /**
     * Return the state of this traffic light detector.
     * @return true if one or more GTUs are currently detected; false of no GTUs are currently detected
     */
    public final boolean getOccupancy()
    {
        return this.currentGTUs.size() > 0;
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
    public Length getHeight()
    {
        return Length.ZERO;
    }

    @Override
    public String getFullId()
    {
        return this.uniqueId;
    }

    @Override
    public DetectorType getType()
    {
        return this.type;
    }

    @Override
    public final String toString()
    {
        return "TrafficLightDetector [id=" + this.id + ", entryA=" + this.entryA + ", exitB=" + this.exitB + ", currentGTUs="
                + this.currentGTUs + ", lanes=" + this.lanes + ", geometry=" + this.absoluteContour + "]";
    }

    /**
     * Embedded detectors used by a TrafficLightDetector.
     * <p>
     * Copyright (c) 2013-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved.
     * <br>
     * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
     * </p>
     * @author Alexander Verbraeck
     * @author Peter Knoppers
     * @author Wouter Schakel
     */
    public class StartEndDetector extends LaneDetector
    {
        /**
         * Construct a new StartEndDetector.
         * @param id the name of the new StartEndDetector
         * @param lane the lane of the new StartEndDetector
         * @param longitudinalPosition the longitudinal position of the new StartEndDetector
         * @param positionType the position on the GTUs that triggers the new StartEndDetector
         * @param detectorType detector type.
         * @throws NetworkException when the network is inconsistent
         */
        public StartEndDetector(final String id, final Lane lane, final Length longitudinalPosition, final Type positionType,
                final DetectorType detectorType) throws NetworkException
        {
            super(id, lane, longitudinalPosition, positionType, detectorType);
        }

        @Override
        protected final void triggerResponse(final LaneBasedGtu gtu)
        {
            TrafficLightDetector.this.signalDetection(this, gtu);
        }

        @Override
        public final String toString()
        {
            return "StartEndDetector [parent=" + TrafficLightDetector.this.getId() + "]";
        }

        /**
         * Returns the parent TrafficLightDetector.
         * @return parent.
         */
        public TrafficLightDetector getParent()
        {
            return TrafficLightDetector.this;
        }

    }

}
