package org.opentrafficsim.editor.extensions.map;

import org.djutils.draw.bounds.Bounds2d;
import org.djutils.draw.line.Polygon2d;
import org.djutils.draw.point.DirectedPoint2d;
import org.opentrafficsim.animation.road.PriorityAnimation.PriorityData;
import org.opentrafficsim.base.geometry.OtsShape;
import org.opentrafficsim.editor.extensions.Adapters;
import org.opentrafficsim.road.network.CrossSectionLink.Priority;

/**
 * Priority data for in the editor.
 * <p>
 * Copyright (c) 2024-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class MapPriorityData implements PriorityData
{

    /** Link data. */
    private final MapLinkData linkData;

    /** Location. */
    private final DirectedPoint2d location;

    /** Bounds. */
    private final Bounds2d bounds = new Bounds2d(2.0, 2.0);

    /** Absolute contour. */
    private final Polygon2d absoluteContour;

    /** Relative contour. */
    private final Polygon2d relativeContour;

    /**
     * Constructor.
     * @param linkData link data.
     */
    public MapPriorityData(final MapLinkData linkData)
    {
        this.location = linkData.getCenterLine().getLocationFractionExtended(0.5);
        this.linkData = linkData;
        this.absoluteContour = OtsShape.boundsAsAbsoluteContour(this);
        this.relativeContour =
                new Polygon2d(0.0, OtsShape.toRelativeTransform(this.location).transform(this.absoluteContour.iterator()));
    }

    @Override
    public DirectedPoint2d getLocation()
    {
        return this.location;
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
    public Bounds2d getRelativeBounds()
    {
        return this.bounds;
    }

    @Override
    public boolean isAllStop()
    {
        return is(Priority.ALL_STOP);
    }

    @Override
    public boolean isBusStop()
    {
        return is(Priority.BUS_STOP);
    }

    @Override
    public boolean isNone()
    {
        return is(Priority.NONE);
    }

    @Override
    public boolean isPriority()
    {
        return is(Priority.PRIORITY);
    }

    @Override
    public boolean isStop()
    {
        return is(Priority.STOP);
    }

    @Override
    public boolean isYield()
    {
        return is(Priority.YIELD);
    }

    /**
     * Returns whether the link priority equals the given priority.
     * @param priority priority to compare to
     * @return whether the link priority equals the given priority
     */
    private boolean is(final Priority priority)
    {
        return priority.equals(Adapters.parseOrNull(this.linkData.getEval().get(),
                this.linkData.getNode().getAttributeValueOrDefault("Priority"), Priority.class));
    }

    @Override
    public String toString()
    {
        return "Priority " + this.linkData.getId();
    }

}
