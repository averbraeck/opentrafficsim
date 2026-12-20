
package org.opentrafficsim.xml.generated;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;


/**
 * <p>Java class for TrafficLightsType complex type</p>.
 * 
 * <p>The following schema fragment specifies the expected content contained within this class.</p>
 * 
 * <pre>{@code
 * <complexType name="TrafficLightsType">
 *   <complexContent>
 *     <extension base="{http://www.opentrafficsim.org/ots}LaneBasedObjectGroupType">
 *       <sequence>
 *         <element name="TrafficLight" type="{http://www.opentrafficsim.org/ots}TrafficLightType" maxOccurs="unbounded"/>
 *       </sequence>
 *     </extension>
 *   </complexContent>
 * </complexType>
 * }</pre>
 * 
 * 
 */
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "TrafficLightsType", propOrder = {
    "trafficLight"
})
@SuppressWarnings("all") public class TrafficLightsType
    extends LaneBasedObjectGroupType
    implements Serializable
{

    private static final long serialVersionUID = 10102L;
    @XmlElement(name = "TrafficLight", required = true)
    protected List<TrafficLightType> trafficLight;

    /**
     * Gets the value of the trafficLight property.
     * 
     * <p>This accessor method returns a reference to the live list,
     * not a snapshot. Therefore any modification you make to the
     * returned list will be present inside the JAXB object.
     * This is why there is not a <CODE>set</CODE> method for the trafficLight property.</p>
     * 
     * <p>
     * For example, to add a new item, do as follows:
     * </p>
     * <pre>
     * getTrafficLight().add(newItem);
     * </pre>
     * 
     * 
     * <p>
     * Objects of the following type(s) are allowed in the list
     * {@link TrafficLightType }
     * </p>
     * 
     * 
     * @return
     *     The value of the trafficLight property.
     */
    public List<TrafficLightType> getTrafficLight() {
        if (trafficLight == null) {
            trafficLight = new ArrayList<>();
        }
        return this.trafficLight;
    }

}
