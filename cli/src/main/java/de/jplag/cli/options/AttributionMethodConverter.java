package de.jplag.cli.options;

import de.jplag.analysis.attribution.AttributionMethods;

import picocli.CommandLine;

/**
 * Helper class for picocli to check that an input names an available attribution method.
 */
public class AttributionMethodConverter implements CommandLine.ITypeConverter<String> {
    @Override
    public String convert(String value) {
        try {
            AttributionMethods.get(value);
        } catch (IllegalArgumentException exception) {
            throw new CommandLine.TypeConversionException(exception.getMessage());
        }

        return value;
    }
}
