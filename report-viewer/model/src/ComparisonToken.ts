import type { NormalizationRegion } from './NormalizationAnalysis'

/** A token in the stream used to compare one submission. */
export interface ComparisonToken {
  index: number
  type: string
  region: NormalizationRegion | null
  fileEnd: boolean
  correspondenceKey: number
}
