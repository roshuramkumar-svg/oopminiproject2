package lumen;

// INHERITANCE: A habit extends the shared Item class.
public class Habit extends Item {
    private final String cadence;

    // INHERITANCE: Creates a habit with its repeat cadence.
    public Habit(String title, String cadence) {
        super(title);
        this.cadence = cadence;
    }

    // HABIT: Returns how often the habit repeats.
    public String getCadence() {
        return cadence;
    }
}
