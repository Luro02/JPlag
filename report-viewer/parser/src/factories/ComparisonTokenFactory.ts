import type { ComparisonToken } from '@jplag/model'
import slash from 'slash'

export class ComparisonTokenFactory {
  static getTokens(json: string): ComparisonToken[] {
    const tokens: ComparisonToken[] = JSON.parse(json)
    return tokens.map((token) => ({
      ...token,
      region: token.region ? { ...token.region, file: slash(token.region.file) } : null
    }))
  }
}
