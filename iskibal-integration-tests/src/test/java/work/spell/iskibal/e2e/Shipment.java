package work.spell.iskibal.e2e;

import module java.base;

/// Test fixture for object construction, static factories and Java interop.
public class Shipment {

    /// Maximum weight in kilograms, a static constant referenced from rules.
    public static final int MAX_WEIGHT = 1000;

    /// The shipment used when nothing was ordered.
    public static final Shipment NONE = new Shipment("none", 0);

    private final String destination;
    private final int weight;
    private ShipmentStatus status = ShipmentStatus.PENDING;
    private int priority;

    public Shipment() {
        this("unknown", 0);
    }

    public Shipment(String destination, int weight) {
        this.destination = destination;
        this.weight = weight;
    }

    /// Static factory taking a primitive parameter.
    public static Shipment express(String destination, int weight) {
        Shipment shipment = new Shipment(destination, weight);
        shipment.priority = 1;
        return shipment;
    }

    public String getDestination() {
        return destination;
    }

    public int getWeight() {
        return weight;
    }

    public ShipmentStatus getStatus() {
        return status;
    }

    public void setStatus(ShipmentStatus status) {
        this.status = status;
    }

    public int getPriority() {
        return priority;
    }

    /// Instance method with a primitive parameter.
    public void raisePriority(int levels) {
        priority += levels;
    }

    /// Overloaded instance method: the `long` variant must win for numeric
    /// arguments, as it is wider.
    public String describe(int detail) {
        return "int:" + detail;
    }

    public String describe(long detail) {
        return "long:" + detail;
    }
}
