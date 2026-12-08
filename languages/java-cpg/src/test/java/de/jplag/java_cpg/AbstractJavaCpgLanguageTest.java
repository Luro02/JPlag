package de.jplag.java_cpg;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.jplag.ParsingException;
import de.jplag.Token;
import de.jplag.TokenPrinterUtils;
import de.jplag.TokenType;

/**
 * Basic test class for testing the Java language module.
 */
public abstract class AbstractJavaCpgLanguageTest {

    protected static final Path BASE_PATH = Path.of("src", "test", "resources", "java");
    private static final String LOG_MESSAGE = "Tokens of {}: {}";
    private final Logger logger = LoggerFactory.getLogger(AbstractJavaCpgLanguageTest.class);
    private JavaCpgLanguage language;

    /**
     * Sets up the base directory and the language module.
     */
    @BeforeEach
    void setUp() {
        language = new JavaCpgLanguage();
        assertTrue(Files.isDirectory(BASE_PATH), "Could not find base directory!");
    }

    /**
     * Parses a java file in the fixture directory and returns the list of token types.
     * @param fileName is the name of the file to parse.
     * @param transform activates the transformation steps of the cpg pipeline.
     * @return the token types.
     * @throws ParsingException if parsing fails.
     */
    protected List<TokenType> parseJavaFile(String fileName, boolean transform) throws ParsingException {
        List<Token> parsedTokens = language.parse(Set.of(BASE_PATH.resolve(fileName)), transform);
        List<TokenType> tokenTypes = parsedTokens.stream().map(Token::getType).toList();
        logger.info(LOG_MESSAGE, fileName, tokenTypes);
        logger.info(TokenPrinterUtils.printTokensByFile(parsedTokens));
        return tokenTypes;
    }

}