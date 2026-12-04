import type { Match } from './Match'
import type { NormalizationRegion } from './NormalizationAnalysis'

/**
 * Describes a match in a single file.
 */
export class MatchInSingleFile {
  private readonly _match: Match
  private readonly _index: 1 | 2

  constructor(
    match: Match,
    index: 1 | 2,
    readonly displayRegion?: NormalizationRegion
  ) {
    this._match = match
    this._index = index
  }

  /**
   * The match object.
   */
  get match(): Match {
    return this._match
  }

  /**
   * The start line of the match.
   */
  get start(): number {
    if (this.displayRegion) return this.displayRegion.startLine
    if (this._index === 1) {
      return this._match.startInFirst.line
    } else {
      return this._match.startInSecond.line
    }
  }

  /**
   * The end line of the match.
   */
  get end(): number {
    if (this.displayRegion) return this.displayRegion.endLine
    if (this._index === 1) {
      return this._match.endInFirst.line
    } else {
      return this._match.endInSecond.line
    }
  }

  get startColumn(): number {
    if (this.displayRegion) return this.displayRegion.startColumn - 1
    if (this._index === 1) {
      return this._match.startInFirst.column
    } else {
      return this._match.startInSecond.column
    }
  }

  get endColumn(): number {
    if (this.displayRegion) return this.displayRegion.endColumn - 1
    if (this._index === 1) {
      return this._match.endInFirst.column
    } else {
      return this._match.endInSecond.column
    }
  }

  get fileName(): string {
    if (this.displayRegion) return this.displayRegion.file
    if (this._index === 1) {
      return this._match.firstFileName
    } else {
      return this._match.secondFileName
    }
  }

  /**
   * Transformation names associated with matched tokens in this file.
   */
  get transformations(): string[] {
    if (this._index === 1) {
      return this._match.transformationsInFirst ?? []
    } else {
      return this._match.transformationsInSecond ?? []
    }
  }

  get length(): number {
    if (this._index === 1) {
      return this._match.lengthOfFirst
    } else {
      return this._match.lengthOfSecond
    }
  }
}
