package org.opentrafficsim.xml.bindings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Locale;

import org.djunits.value.vdouble.scalar.Length;
import org.djutils.draw.point.Point2d;
import org.junit.jupiter.api.Test;
import org.opentrafficsim.xml.bindings.types.BooleanType;
import org.opentrafficsim.xml.bindings.types.DoubleType;
import org.opentrafficsim.xml.bindings.types.LengthBeginEndType;
import org.opentrafficsim.xml.bindings.types.LengthBeginEndType.LengthBeginEnd;
import org.opentrafficsim.xml.bindings.types.LengthType;
import org.opentrafficsim.xml.bindings.types.Point2dType;

/**
 * Tests marshaling with a maximum number of decimals.
 * <p>
 * Copyright (c) 2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public final class PrecisionAdapterTest
{

    /** Constructor. */
    private PrecisionAdapterTest()
    {
        // do not instantiate test class
    }

    /**
     * Tests DoubleAdapter with precision.
     */
    @Test
    public void testDoublePrecision()
    {
        DoubleAdapter adapter = new DoubleAdapter();
        assertEquals("1.235", adapter.marshal(new DoubleType(1.23456), 3));
        assertEquals("2", adapter.marshal(new DoubleType(1.9999), 3));
        assertEquals("Infinity", adapter.marshal(new DoubleType(Double.POSITIVE_INFINITY), 3));
        assertEquals("{1 + 2}", adapter.marshal(new DoubleType("1 + 2"), 3));
    }

    /**
     * Tests Point2dAdapter with precision.
     */
    @Test
    public void testPoint2dPrecision()
    {
        Point2dAdapter adapter = new Point2dAdapter();
        assertEquals("(1.23, 7.89)", adapter.marshal(new Point2dType(new Point2d(1.23456, 7.89012)), 2));
    }

    /**
     * Tests LengthAdapter with precision.
     */
    @Test
    public void testLengthPrecision()
    {
        Locale.setDefault(Locale.US);
        LengthAdapter adapter = new LengthAdapter();
        assertEquals("1.235 m", adapter.marshal(new LengthType(Length.ofSI(1.23456)), 3));
    }

    /**
     * Tests LengthBeginEndAdapter with precision.
     */
    @Test
    public void testLengthBeginEndPrecision()
    {
        Locale.setDefault(Locale.US);
        LengthBeginEndAdapter adapter = new LengthBeginEndAdapter();
        assertEquals("0.333", adapter.marshal(new LengthBeginEndType(new LengthBeginEnd(1.0 / 3.0)), 3));
        assertEquals("1.235 m", adapter.marshal(new LengthBeginEndType(new LengthBeginEnd(true, Length.ofSI(1.23456))), 3));
        assertEquals("END-1.235 m",
                adapter.marshal(new LengthBeginEndType(new LengthBeginEnd(false, Length.ofSI(1.23456))), 3));
    }

    /**
     * Tests that precision is not supported by default and that negative precision is rejected.
     */
    @Test
    public void testUnsupportedPrecision()
    {
        assertThrows(UnsupportedOperationException.class, () -> new BooleanAdapter().marshal(new BooleanType(true), 3));
        assertThrows(IllegalArgumentException.class, () -> new DoubleAdapter().marshal(new DoubleType(1.23456), -1));
    }

}
