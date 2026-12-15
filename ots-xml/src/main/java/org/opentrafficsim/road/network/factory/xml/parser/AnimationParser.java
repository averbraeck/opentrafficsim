package org.opentrafficsim.road.network.factory.xml.parser;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;

import org.djutils.eval.Eval;
import org.opentrafficsim.animation.Colors;
import org.opentrafficsim.animation.colorer.Colorer;
import org.opentrafficsim.animation.colorer.FixedColorer;
import org.opentrafficsim.animation.data.gtu.AccelerationGtuColorer;
import org.opentrafficsim.animation.data.gtu.DesiredHeadwayGtuColorer;
import org.opentrafficsim.animation.data.gtu.DesiredSpeedGtuColorer;
import org.opentrafficsim.animation.data.gtu.IdGtuColorer;
import org.opentrafficsim.animation.data.gtu.IncentiveGtuColorer;
import org.opentrafficsim.animation.data.gtu.SocialPressureGtuColorer;
import org.opentrafficsim.animation.data.gtu.SpeedGtuColorer;
import org.opentrafficsim.animation.data.gtu.SplitGtuColorer;
import org.opentrafficsim.animation.data.gtu.SynchronizationGtuColorer;
import org.opentrafficsim.animation.data.gtu.TotalDesireGtuColorer;
import org.opentrafficsim.core.gtu.Gtu;
import org.opentrafficsim.road.gtu.tactical.lmrs.IncentiveBusStop;
import org.opentrafficsim.road.gtu.tactical.lmrs.IncentiveCourtesy;
import org.opentrafficsim.road.gtu.tactical.lmrs.IncentiveKeep;
import org.opentrafficsim.road.gtu.tactical.lmrs.IncentiveRoute;
import org.opentrafficsim.road.gtu.tactical.lmrs.IncentiveRouteCourtesy;
import org.opentrafficsim.road.gtu.tactical.lmrs.IncentiveSocioSpeed;
import org.opentrafficsim.road.gtu.tactical.lmrs.IncentiveSpeedWithCourtesy;
import org.opentrafficsim.road.gtu.tactical.util.lmrs.Incentive;
import org.opentrafficsim.road.network.factory.xml.XmlParserException;
import org.opentrafficsim.xml.bindings.types.ClassType;
import org.opentrafficsim.xml.bindings.types.StringType;
import org.opentrafficsim.xml.generated.Animation;

import jakarta.xml.bind.JAXBElement;

/**
 * Animation parser.
 * <p>
 * Copyright (c) 2026-2026 Delft University of Technology, PO Box 5, 2600 AA, Delft, the Netherlands. All rights reserved.<br>
 * BSD-style license. See <a href="https://opentrafficsim.org/docs/license.html">OpenTrafficSim License</a>.
 * @author Wouter Schakel
 */
public final class AnimationParser
{

    /**
     * Constructor.
     */
    private AnimationParser()
    {
    }

    /**
     * Returns a list of GTU colorers if it is defined in XML, or {@code null} otherwise.
     * @param animation animation tag
     * @param eval eval
     * @return a list of GTU colorers if it is defined in XML, or {@code null} otherwise
     * @throws XmlParserException on parser exception
     */
    @SuppressWarnings("unchecked")
    public static List<Colorer<? super Gtu>> getGtuColorers(final Animation animation, final Eval eval)
            throws XmlParserException
    {
        if (animation == null || animation.getGtuColorers() == null)
        {
            return null;
        }
        List<Colorer<? super Gtu>> list = new ArrayList<>();
        for (JAXBElement<?> element : animation.getGtuColorers().getDefaultOrIncentiveOrClazz())
        {
            String name = element.getName().getLocalPart();
            Object value = element.getValue();
            Colorer<? super Gtu> colorer = null;
            switch (name)
            {
                case "Default":
                    if (value instanceof String s)
                    {
                        String str = new StringType(s, s.startsWith("{")).get(eval);
                        colorer = switch (str)
                        {
                            case "ID" -> new IdGtuColorer();
                            case "SPEED" -> new SpeedGtuColorer();
                            case "ACCELERATION" -> new AccelerationGtuColorer();
                            case "BLUE" -> new FixedColorer<>(Colors.OTS_BLUE, "Blue");
                            case "DESIRED_SPEED" -> new DesiredSpeedGtuColorer();
                            case "SPLIT" -> new SplitGtuColorer();
                            case "SYNCHRONIZATION" -> new SynchronizationGtuColorer();
                            case "DESIRED_HEADWAY" -> new DesiredHeadwayGtuColorer();
                            case "TOTAL_DESIRE" -> new TotalDesireGtuColorer();
                            case "SOCIAL_PRESSURE" -> new SocialPressureGtuColorer();
                            default -> throw new XmlParserException("Unknown default value for GTU colorer: " + str);
                        };
                    }
                    break;
                case "Incentive":
                    if (value instanceof String s)
                    {
                        String str = new StringType(s, s.startsWith("{")).get(eval);
                        Class<? extends Incentive> clazz = switch (str)
                        {
                            case "ROUTE" -> IncentiveRoute.class;
                            case "SPEED_WITH_COURTESY" -> IncentiveSpeedWithCourtesy.class;
                            case "KEEP" -> IncentiveKeep.class;
                            case "COURTESY" -> IncentiveCourtesy.class;
                            case "ROUTE_COURTESY" -> IncentiveRouteCourtesy.class;
                            case "SOCIO_SPEED" -> IncentiveSocioSpeed.class;
                            case "BUS_STOP" -> IncentiveBusStop.class;
                            default -> throw new XmlParserException("Unknown incentive value for GTU colorer: " + str);
                        };
                        if (clazz != null)
                        {
                            colorer = new IncentiveGtuColorer(clazz);
                        }
                    }
                    break;
                case "Class":
                    if (value instanceof ClassType ct)
                    {
                        Class<?> clazz = ct.get(eval);
                        if (Colorer.class.isAssignableFrom(clazz))
                        {
                            try
                            {
                                Constructor<?> c = clazz.getConstructor();
                                colorer = (Colorer<? super Gtu>) c.newInstance();
                            }
                            catch (NoSuchMethodException exception)
                            {
                                throw new XmlParserException("Class for GTU colorer has no empty constructor.", exception);
                            }
                            catch (SecurityException | InstantiationException | IllegalAccessException
                                    | IllegalArgumentException | InvocationTargetException exception)
                            {
                                // fall back via colorer == null
                            }
                        }
                    }
                    if (colorer == null)
                    {
                        throw new XmlParserException("Unknown Class for GTU colorer");
                    }
                    // value is a String (assuming ClassNameType maps to String)
                    break;
                default:
                    throw new XmlParserException("Unknown GTU colorer: " + name);
            }
            if (colorer != null)
            {
                list.add(colorer);
            }
        }
        return list;
    }

}
