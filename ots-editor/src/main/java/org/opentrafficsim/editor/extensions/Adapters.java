package org.opentrafficsim.editor.extensions;

import java.awt.Color;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import org.djunits.value.vdouble.scalar.Angle;
import org.djunits.value.vdouble.scalar.Direction;
import org.djunits.value.vdouble.scalar.Length;
import org.djunits.value.vdouble.scalar.LinearDensity;
import org.djutils.draw.point.Point2d;
import org.djutils.eval.Eval;
import org.djutils.exceptions.Throw;
import org.opentrafficsim.base.OtsRuntimeException;
import org.opentrafficsim.base.StripeElement.StripeLateralSync;
import org.opentrafficsim.editor.XsdTreeNode;
import org.opentrafficsim.road.network.CrossSectionLink.Priority;
import org.opentrafficsim.xml.bindings.AngleAdapter;
import org.opentrafficsim.xml.bindings.ArcDirectionAdapter;
import org.opentrafficsim.xml.bindings.BooleanAdapter;
import org.opentrafficsim.xml.bindings.ColorAdapter;
import org.opentrafficsim.xml.bindings.DirectionAdapter;
import org.opentrafficsim.xml.bindings.DoubleAdapter;
import org.opentrafficsim.xml.bindings.DoublePositiveAdapter;
import org.opentrafficsim.xml.bindings.DoublePositiveInclusiveAdapter;
import org.opentrafficsim.xml.bindings.ExpressionAdapter;
import org.opentrafficsim.xml.bindings.IntegerAdapter;
import org.opentrafficsim.xml.bindings.LengthAdapter;
import org.opentrafficsim.xml.bindings.LengthBeginEndAdapter;
import org.opentrafficsim.xml.bindings.LinearDensityAdapter;
import org.opentrafficsim.xml.bindings.Point2dAdapter;
import org.opentrafficsim.xml.bindings.PriorityAdapter;
import org.opentrafficsim.xml.bindings.StringAdapter;
import org.opentrafficsim.xml.bindings.StripeLateralSyncAdapter;
import org.opentrafficsim.xml.bindings.types.ArcDirectionType.ArcDirection;
import org.opentrafficsim.xml.bindings.types.ExpressionType;
import org.opentrafficsim.xml.bindings.types.LengthBeginEndType.LengthBeginEnd;

/**
 * Class that houses static instances of adapters, for common usage within the editor.
 * <p>
 * Copyright (c) 2023-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved. <br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * </p>
 * @author Alexander Verbraeck
 * @author Wouter Schakel
 */
public final class Adapters
{

    /** Map of adapters per output type. */
    private static final Map<Class<?>, ExpressionAdapter<?, ?>> ADAPTERS = new LinkedHashMap<>();

    /** Adapter for positive doubles, excluding 0.0. */
    public static final DoublePositiveAdapter DOUBLE_POSITIVE_ADAPTER = new DoublePositiveAdapter();

    /** Adapter for positive doubles, including 0.0. */
    public static final DoublePositiveInclusiveAdapter DOUBLE_POSITIVE_INCLUSIVE_ADAPTER = new DoublePositiveInclusiveAdapter();

    /** Maximum number of decimals for coordinates written in the editor. */
    public static final int PRECISION_COORDINATE = 3;

    /** Maximum number of decimals for directions written in the editor. */
    public static final int PRECISION_DIRECTION = 3;

    /** Maximum number of decimals for lengths and positions written in the editor. */
    public static final int PRECISION_LENGTH = 3;

    /** Maximum number of decimals for other double values written in the editor. */
    public static final int PRECISION_DOUBLE = 3;

    static
    {
        ADAPTERS.put(Angle.class, new AngleAdapter());
        ADAPTERS.put(ArcDirection.class, new ArcDirectionAdapter());
        ADAPTERS.put(Boolean.class, new BooleanAdapter());
        ADAPTERS.put(Color.class, new ColorAdapter());
        ADAPTERS.put(Direction.class, new DirectionAdapter());
        ADAPTERS.put(Double.class, new DoubleAdapter());
        ADAPTERS.put(Integer.class, new IntegerAdapter());
        ADAPTERS.put(Length.class, new LengthAdapter());
        ADAPTERS.put(LengthBeginEnd.class, new LengthBeginEndAdapter());
        ADAPTERS.put(LinearDensity.class, new LinearDensityAdapter());
        ADAPTERS.put(Point2d.class, new Point2dAdapter());
        ADAPTERS.put(Priority.class, new PriorityAdapter());
        ADAPTERS.put(String.class, new StringAdapter());
        ADAPTERS.put(StripeLateralSync.class, new StripeLateralSyncAdapter());
    }

    /** Constructor. */
    private Adapters()
    {

    }

    /**
     * Returns an adapter for the given class. Adapters are only provided for known classes. This is to limit the number of
     * adapters in memory, as these are stateless. Adapters are available for: Angle, ArcDirection, Boolean, Color, Direction,
     * Double, Integer, Length, LengthBeginEnd, LinearDensity, Point2d, Priority, String, and StripeLateralSync.
     * @param <T> output type of the adapter.
     * @param <E> expression type of the adapter.
     * @param clazz class of the output type of the adapter.
     * @return adapter.
     */
    @SuppressWarnings("unchecked")
    public static <T, E extends ExpressionType<T>> ExpressionAdapter<T, E> get(final Class<T> clazz)
    {
        Throw.when(!ADAPTERS.containsKey(clazz), OtsRuntimeException.class,
                "No adapter for class %s available. Add it in the static code block of Adapters or create one directly.",
                clazz);
        return (ExpressionAdapter<T, E>) ADAPTERS.get(clazz);
    }

    /**
     * Returns the value of a string with the adapter registered for the given class, or {@code null} if the value is
     * {@code null} or invalid.
     * @param <T> type of the value after unmarshaling.
     * @param eval expression evaluator.
     * @param value value, can be {@code null}.
     * @param clazz class for which to obtain the adapter.
     * @return unmarshaled value, or {@code null} if the value is {@code null} or invalid.
     */
    public static <T> T parseOrNull(final Eval eval, final String value, final Class<T> clazz)
    {
        return parseOrNull(eval, value, get(clazz), null);
    }

    /**
     * Returns the value of a string with the given adapter, or {@code null} if the value is {@code null} or invalid.
     * @param <T> type of the value after unmarshaling.
     * @param eval expression evaluator.
     * @param value value, can be {@code null}.
     * @param adapter adapter for values of type T.
     * @return unmarshaled value, or {@code null} if the value is {@code null} or invalid.
     */
    public static <T> T parseOrNull(final Eval eval, final String value, final ExpressionAdapter<T, ?> adapter)
    {
        return parseOrNull(eval, value, adapter, null);
    }

    /**
     * Returns the value of a string with the adapter registered for the given class, or {@code null} if the value is
     * {@code null} or invalid.
     * @param <T> type of the value after unmarshaling.
     * @param eval expression evaluator.
     * @param value value, can be {@code null}.
     * @param clazz class for which to obtain the adapter.
     * @param onInvalid execution when the value is invalid, may be {@code null}.
     * @return unmarshaled value, or {@code null} if the value is {@code null} or invalid.
     */
    public static <T> T parseOrNull(final Eval eval, final String value, final Class<T> clazz, final Runnable onInvalid)
    {
        return parseOrNull(eval, value, get(clazz), onInvalid);
    }

    /**
     * Returns the value of a string with the given adapter, or {@code null} if the value is {@code null} or invalid.
     * @param <T> type of the value after unmarshaling.
     * @param eval expression evaluator.
     * @param value value, can be {@code null}.
     * @param adapter adapter for values of type T.
     * @param onInvalid execution when the value is invalid, may be {@code null}.
     * @return unmarshaled value, or {@code null} if the value is {@code null} or invalid.
     */
    public static <T> T parseOrNull(final Eval eval, final String value, final ExpressionAdapter<T, ?> adapter,
            final Runnable onInvalid)
    {
        try
        {
            return value == null ? null : adapter.unmarshal(value).get(eval);
        }
        catch (IllegalArgumentException ex)
        {
            // illegal or missing value for adapter
            if (onInvalid != null)
            {
                onInvalid.run();
            }
            return null;
        }
    }

    /**
     * Executes with the evaluated value of an attribute. The execution is only invoked if the value is valid. If the value is
     * {@code null}, the execution is invoked with a {@code null} value.
     * @param <T> type of the value to set.
     * @param execution execution that receives a successfully derived value.
     * @param treeNode node that has the attribute.
     * @param attribute name of the attribute.
     * @param clazz class for which to obtain the adapter.
     */
    public static <T> void executeForAttribute(final Consumer<T> execution, final XsdTreeNode treeNode,
            final String attribute, final Class<T> clazz)
    {
        executeForAttribute(execution, treeNode, attribute, clazz, null);
    }

    /**
     * Executes with the evaluated value of an attribute. The execution is only invoked if the value is valid. If the value is
     * {@code null}, the execution is invoked with a {@code null} value.
     * @param <T> type of the value to set.
     * @param execution execution that receives a successfully derived value.
     * @param treeNode node that has the attribute.
     * @param attribute name of the attribute.
     * @param clazz class for which to obtain the adapter.
     * @param onInvalid execution when the value is invalid, may be {@code null}.
     */
    public static <T> void executeForAttribute(final Consumer<T> execution, final XsdTreeNode treeNode,
            final String attribute, final Class<T> clazz, final Runnable onInvalid)
    {
        execute(execution, treeNode, attribute, true, clazz, onInvalid);
    }

    /**
     * Executes with the evaluated value of an attribute. The execution is only invoked if the value is valid and not
     * {@code null}.
     * @param <T> type of the value to set.
     * @param execution execution that receives a successfully derived value.
     * @param treeNode node that has the attribute.
     * @param attribute name of the attribute.
     * @param clazz class for which to obtain the adapter.
     */
    public static <T> void executeForNonNullAttribute(final Consumer<T> execution, final XsdTreeNode treeNode,
            final String attribute, final Class<T> clazz)
    {
        executeForNonNullAttribute(execution, treeNode, attribute, clazz, null);
    }

    /**
     * Executes with the evaluated value of an attribute. The execution is only invoked if the value is valid and not
     * {@code null}.
     * @param <T> type of the value to set.
     * @param execution execution that receives a successfully derived value.
     * @param treeNode node that has the attribute.
     * @param attribute name of the attribute.
     * @param clazz class for which to obtain the adapter.
     * @param onInvalid execution when the value is invalid, may be {@code null}.
     */
    public static <T> void executeForNonNullAttribute(final Consumer<T> execution, final XsdTreeNode treeNode,
            final String attribute, final Class<T> clazz, final Runnable onInvalid)
    {
        execute(execution, treeNode, attribute, false, clazz, onInvalid);
    }

    /**
     * Executes with the evaluated value of a node. The execution is only invoked if the value is valid. If the value is
     * {@code null}, the execution is invoked with a {@code null} value.
     * @param <T> type of the value to set.
     * @param execution execution that receives a successfully derived value.
     * @param treeNode node that has the value.
     * @param clazz class for which to obtain the adapter.
     */
    public static <T> void executeForValue(final Consumer<T> execution, final XsdTreeNode treeNode,
            final Class<T> clazz)
    {
        executeForValue(execution, treeNode, clazz, null);
    }

    /**
     * Executes with the evaluated value of a node. The execution is only invoked if the value is valid. If the value is
     * {@code null}, the execution is invoked with a {@code null} value.
     * @param <T> type of the value to set.
     * @param execution execution that receives a successfully derived value.
     * @param treeNode node that has the value.
     * @param clazz class for which to obtain the adapter.
     * @param onInvalid execution when the value is invalid, may be {@code null}.
     */
    public static <T> void executeForValue(final Consumer<T> execution, final XsdTreeNode treeNode,
            final Class<T> clazz, final Runnable onInvalid)
    {
        execute(execution, treeNode, null, true, clazz, onInvalid);
    }

    /**
     * Executes with the evaluated value of a node. The execution is only invoked if the value is valid and not {@code null}.
     * @param <T> type of the value to set.
     * @param execution execution that receives a successfully derived value.
     * @param treeNode node that has the value.
     * @param clazz class for which to obtain the adapter.
     */
    public static <T> void executeForNonNullValue(final Consumer<T> execution, final XsdTreeNode treeNode,
            final Class<T> clazz)
    {
        executeForNonNullValue(execution, treeNode, clazz, null);
    }

    /**
     * Executes with the evaluated value of a node. The execution is only invoked if the value is valid and not {@code null}.
     * @param <T> type of the value to set.
     * @param execution execution that receives a successfully derived value.
     * @param treeNode node that has the value.
     * @param clazz class for which to obtain the adapter.
     * @param onInvalid execution when the value is invalid, may be {@code null}.
     */
    public static <T> void executeForNonNullValue(final Consumer<T> execution, final XsdTreeNode treeNode,
            final Class<T> clazz, final Runnable onInvalid)
    {
        execute(execution, treeNode, null, false, clazz, onInvalid);
    }

    /**
     * Executes with the evaluated value of an attribute or node. The execution is only invoked if the value is valid. If the
     * value is {@code null}, the execution is invoked with a {@code null} value if {@code null} is accepted.
     * @param <T> type of the value to set.
     * @param execution execution that receives a successfully derived value.
     * @param treeNode node that has the attribute or value.
     * @param attribute name of the attribute, or {@code null} to read the node value.
     * @param acceptNull whether to accept a {@code null} value.
     * @param clazz class for which to obtain the adapter.
     * @param onInvalid execution when the value is invalid, may be {@code null}.
     */
    private static <T> void execute(final Consumer<T> execution, final XsdTreeNode treeNode, final String attribute,
            final boolean acceptNull, final Class<T> clazz, final Runnable onInvalid)
    {
        String value = attribute == null ? treeNode.getValueOrDefault() : treeNode.getAttributeValueOrDefault(attribute);
        if (value == null)
        {
            if (acceptNull)
            {
                execution.accept(null);
            }
            return;
        }
        try
        {
            execution.accept(get(clazz).unmarshal(value).get(treeNode.getRoot().getEval()));
        }
        catch (IllegalArgumentException ex)
        {
            // illegal or missing value for adapter, keep the old value
            if (onInvalid != null)
            {
                onInvalid.run();
            }
        }
        catch (Exception ex)
        {
            throw new OtsRuntimeException("Unexpected exception", ex);
        }
    }

    /**
     * Add an adapter for the given class.
     * @param <T> output type of the adapter.
     * @param <E> expression type of the adapter.
     * @param clazz class of the output type of the adapter.
     * @param adapter adapter.
     */
    public static <T, E extends ExpressionType<T>> void set(final Class<T> clazz, final ExpressionAdapter<T, E> adapter)
    {
        Throw.whenNull(clazz, "Class may not be null.");
        Throw.whenNull(adapter, "Adapter may not be null.");
        ADAPTERS.put(clazz, adapter);
    }

    /**
     * Returns a {@link String} that can be set as (attribute) value in a {@link XsdTreeNode}.
     * @param <T> base type
     * @param <E> expression type
     * @param clazz class of type
     * @param value expression value
     * @return a {@link String} that can be set as (attribute) value in a {@link XsdTreeNode}
     */
    public static <T, E extends ExpressionType<T>> String toValue(final Class<T> clazz, final E value)
    {
        return get(clazz).marshal(value);
    }

    /**
     * Returns a {@link String} that can be set as (attribute) value in a {@link XsdTreeNode}, using a maximum number of
     * decimals.
     * @param <T> base type
     * @param <E> expression type
     * @param clazz class of type
     * @param value expression value
     * @param precision maximum number of decimals
     * @return a {@link String} that can be set as (attribute) value in a {@link XsdTreeNode}
     */
    public static <T, E extends ExpressionType<T>> String toValue(final Class<T> clazz, final E value, final int precision)
    {
        return get(clazz).marshal(value, precision);
    }

}
