import type {
  NormalizationAnalysis,
  NormalizationStream,
  NormalizationSubmission,
  NormalizationToken
} from '@jplag/model'
import slash from 'slash'

/**
 * Factory class for parsing normalization analysis reports.
 */
export class NormalizationAnalysisFactory {
  /**
   * Parses the normalization manifest and normalizes its submission archive paths.
   *
   * @param json the manifest JSON string
   */
  public static getAnalysis(json: string): NormalizationAnalysis {
    const analysis: NormalizationAnalysis = JSON.parse(json)
    return {
      ...analysis,
      submissions: Object.fromEntries(
        Object.entries(analysis.submissions).map(([submissionId, path]) => [
          submissionId,
          slash(path)
        ])
      )
    }
  }

  /**
   * Restores token indices from stream order when the archive omits them.
   *
   * @param json the submission JSON string
   */
  public static getSubmission(json: string): NormalizationSubmission {
    type ArchivedToken = Omit<NormalizationToken, 'index'> & { index?: number }
    const { streams }: { streams: NormalizationStream[] | Record<string, ArchivedToken[]> } =
      JSON.parse(json)
    const configurations = Array.isArray(streams)
      ? streams
      : Object.entries(streams).map(([configurationId, tokens]) => ({ configurationId, tokens }))
    return {
      streams: configurations.map((stream) => ({
        ...stream,
        tokens: stream.tokens.map((token, index) => ({
          ...token,
          index: token.index ?? index,
          region: token.region && { ...token.region, file: slash(token.region.file) }
        }))
      }))
    }
  }
}
