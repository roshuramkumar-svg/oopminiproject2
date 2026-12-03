package lumen;

import java.math.BigDecimal;
import java.time.LocalDate;

// INHERITANCE: An expense extends the shared Item class.
public class Expense extends Item {
    private final BigDecimal amount;
    private final String category;
    private final String currency;
    private final String description;
    private final String type;
    private final String date;

    // INHERITANCE: Keeps the natural-language parser's compact constructor compatible.
    public Expense(String title, BigDecimal amount, String category) {
        this(title, amount, category, "AED", "", "Expense", LocalDate.now().toString());
    }

    public Expense(String title, BigDecimal amount, String category, String currency,
            String description, String type, String date) {
        super(title);
        this.amount = amount;
        this.category = category;
        this.currency = currency;
        this.description = description;
        this.type = type;
        this.date = date;
    }

    // EXPENSE: Returns the expense amount.
    public BigDecimal getAmount() {
        return amount;
    }

    // EXPENSE: Returns the expense category.
    public String getCategory() {
        return category;
    }

    public String getCurrency() {
        return currency;
    }

    public String getDescription() {
        return description;
    }

    public String getType() {
        return type;
    }

    public String getDate() {
        return date;
    }
}
