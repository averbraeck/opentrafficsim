package org.opentrafficsim.xml.bindings;

import org.djutils.exceptions.Throw;
import org.opentrafficsim.xml.bindings.types.DoubleType;

/**
 * Adapter for Double expression type (unit interval).
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Wouter Schakel
 */
public class DoubleUnitIntervalAdapter extends ExpressionAdapter<Double, DoubleType>
{

    /**
     * Constructor.
     */
    public DoubleUnitIntervalAdapter()
    {
        //
    }

    @Override
    public DoubleType unmarshal(final String field)
    {
        if (isExpression(field))
        {
            DoubleType type = new DoubleType(trimBrackets(field));
            type.setExpressionCheck((v) -> v.doubleValue() >= 0.0 && v.doubleValue() <= 1.0);
            return type;
        }
        double value = Double.valueOf(field);
        Throw.when(value < 0.0 || value > 1.0, IllegalArgumentException.class,
                "DoubleUnitInterval value %s is not in unit interval.", value);
        return new DoubleType(value);
    }

    @Override
    public String marshal(final DoubleType value)
    {
        Throw.when(!value.isExpression() && (value.getValue() < 0.0 || value.getValue() > 1.0), IllegalArgumentException.class,
                "DoubleUnitInterval value %s is not in unit interval.", value.getValue());
        return super.marshal(value);
    }

    @Override
    public String marshal(final DoubleType value, final int precision)
    {
        Throw.when(!value.isExpression() && (value.getValue() < 0.0 || value.getValue() > 1.0), IllegalArgumentException.class,
                "DoubleUnitInterval value %s is not in unit interval.", value.getValue());
        return marshalAsExpressionOrValue(value, (d) -> format(d, precision));
    }

}
