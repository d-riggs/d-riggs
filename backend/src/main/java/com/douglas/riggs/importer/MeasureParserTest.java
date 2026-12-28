package com.douglas.riggs.importer;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class MeasureParserTest {

    /** raw measure, expected quantity, expected unit. Real strings from TheMealDB. */
    @ParameterizedTest(name = "\"{0}\" -> {1} {2}")
    @CsvSource(delimiter = '|', nullValues = "null", value = {
            "800g                      | 800    | g",
            "1 clove                   | 1      | clove",
            "2 cloves                  | 2      | clove",
            "1/2 tsp                   | 0.5    | tsp",
            "1 1/2 cups                | 1.5    | cup",
            "2 tablespoons             | 2      | tbsp",
            "3 tbs                     | 3      | tbsp",
            "1 tblsp                   | 1      | tbsp",
            "2 teaspoons               | 2      | tsp",
            "250ml                     | 250    | ml",
            "1.5kg                     | 1.5    | kg",
            "2 lbs                     | 2      | lb",
            "4 ounces                  | 4      | oz",
            "1 litre                   | 1      | l",
            "200g/7oz                  | 200    | g",
            "½ tsp                     | 0.5    | tsp",
            "1½ cups                   | 1.5    | cup",
            "2-3 cloves                | 2.5    | clove",
            "1 small finely diced      | 1      | null",
            "3 large                   | 3      | null",
            "2                         | 2      | null",
            "1 chopped                 | 1      | null",
            "Pinch                     | 1      | pinch",
            "pinch                     | 1      | pinch",
            "Handful                   | 1      | handful",
            "1 bunch                   | 1      | bunch",
            "3 sprigs                  | 3      | sprig",
            "1 can                     | 1      | can",
            "0.5 cup                   | 0.5    | cup",
    })
    void parsesQuantityAndUnit(String raw, String quantity, String unit) {
        MeasureParser.Parsed parsed = MeasureParser.parse(raw);
        assertThat(parsed.quantity()).isEqualByComparingTo(new BigDecimal(quantity));
        assertThat(parsed.unit()).isEqualTo(unit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"To taste", "to serve", "Garnish", "Juice of 1", "Zest of 1", "For frying", "Chopped",
            "Topping", "Sprigs of fresh", "   "})
    @NullAndEmptySource
    void leavesTextWeCannotInterpretUnparsed(String raw) {
        MeasureParser.Parsed parsed = MeasureParser.parse(raw);
        assertThat(parsed.quantity()).isNull();
        assertThat(parsed.unit()).isNull();
    }
}
