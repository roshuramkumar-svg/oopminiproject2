package lumen;

import java.math.BigDecimal;

// INHERITANCE: A health entry extends the shared Item class.
public class HealthEntry extends Item {
    private final BigDecimal value;
    private final String unit;

    // INHERITANCE: Creates a health entry with a measured value and unit.
    public HealthEntry(String title, BigDecimal value, String unit) {
        super(title);
        this.value = value;
        this.unit = unit;
    }

    // HEALTH: Returns the measured value.
    public BigDecimal getValue() {
        return value;
    }

    // HEALTH: Returns the measurement unit.
    public String getUnit() {
        return unit;
    }
}
