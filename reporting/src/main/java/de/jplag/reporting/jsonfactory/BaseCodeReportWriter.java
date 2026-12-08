package de.jplag.reporting.jsonfactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import de.jplag.FilePathUtil;
import de.jplag.JPlagComparison;
import de.jplag.JPlagResult;
import de.jplag.Match;
import de.jplag.Submission;
import de.jplag.Token;
import de.jplag.reporting.reportobject.model.BaseCodeMatch;
import de.jplag.reporting.reportobject.model.CodePosition;
import de.jplag.reporting.reportobject.writer.JPlagResultWriter;
import de.jplag.util.RelativePath;

/**
 * Writes the comparisons of each Submission to the basecode in its own file.
 */
public class BaseCodeReportWriter {

    private final JPlagResultWriter resultWriter;
    private final Function<Submission, String> submissionToIdFunction;
    private static final String BASEPATH = "basecode";

    /**
     * Creates a new BaseCodeReportWriter.
     * @param submissionToIdFunction Function for translating a submission to a unique id.
     * @param resultWriter Writer used for writing the result.
     */
    public BaseCodeReportWriter(Function<Submission, String> submissionToIdFunction, JPlagResultWriter resultWriter) {
        this.submissionToIdFunction = submissionToIdFunction;
        this.resultWriter = resultWriter;
    }

    /**
     * Writes the basecode of each submission in the result into its own file in the result writer.
     * @param jPlagResult The result containing the submissions.
     */
    public void writeBaseCodeReport(JPlagResult jPlagResult) {
        Set<Submission> submissions = new HashSet<>();

        int numberOfComparisons = jPlagResult.getOptions().maximumNumberOfComparisons();
        List<JPlagComparison> comparisons = jPlagResult.getComparisons(numberOfComparisons);
        for (JPlagComparison comparison : comparisons) {
            submissions.add(comparison.firstSubmission());
            submissions.add(comparison.secondSubmission());
        }
        submissions.forEach(this::writeBaseCodeFile);
    }

    private void writeBaseCodeFile(Submission submission) {
        List<BaseCodeMatch> matches = List.of();
        if (submission.getBaseCodeComparison() != null) {
            JPlagComparison baseCodeComparison = submission.getBaseCodeComparison();
            boolean takeLeft = baseCodeComparison.firstSubmission().equals(submission);
            matches = new ArrayList<>();
            for (Match match : baseCodeComparison.matches()) {
                int startIndex = takeLeft ? match.startOfFirst() : match.startOfSecond();
                int endIndex = takeLeft ? match.endOfFirst() : match.endOfSecond();
                addBaseCodeMatches(matches, submission, startIndex, endIndex);
            }
        }
        resultWriter.addJsonEntry(matches, RelativePath.of(BASEPATH, submissionToIdFunction.apply(submission).concat(".json")));
    }

    private void addBaseCodeMatches(List<BaseCodeMatch> matches, Submission submission, int startIndex, int endIndex) {
        List<Token> tokens = submission.getTokenList();
        int spanStart = startIndex;
        // CPG normalization can move a token across files without changing its source location.
        for (int index = startIndex + 1; index <= endIndex; index++) {
            if (!Objects.equals(tokens.get(spanStart).getFile(), tokens.get(index).getFile())) {
                matches.add(convertToBaseCodeMatch(submission, spanStart, index - 1));
                spanStart = index;
            }
        }
        matches.add(convertToBaseCodeMatch(submission, spanStart, endIndex));
    }

    private BaseCodeMatch convertToBaseCodeMatch(Submission submission, int startIndex, int endIndex) {
        List<Token> tokens = submission.getTokenList().subList(startIndex, endIndex + 1);
        Comparator<? super Token> lineStartComparator = Comparator.comparingInt(Token::getStartLine).thenComparingInt(Token::getStartColumn);
        Comparator<? super Token> lineEndComparator = Comparator.comparingInt(Token::getEndLine).thenComparingInt(Token::getEndColumn);
        Token start = tokens.stream().min(lineStartComparator).orElseThrow();
        Token end = tokens.stream().max(lineEndComparator).orElseThrow();

        CodePosition startPosition = new CodePosition(start.getStartLine(), start.getStartColumn() - 1, startIndex);
        CodePosition endPosition = new CodePosition(end.getEndLine(), end.getEndColumn() - 1, endIndex);
        return new BaseCodeMatch(FilePathUtil.getRelativeSubmissionPath(start.getFile(), submission, submissionToIdFunction).toString(),
                startPosition, endPosition, tokens.size());
    }
}