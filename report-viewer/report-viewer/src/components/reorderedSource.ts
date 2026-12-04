import type { ComparisonSubmissionFile, ComparisonToken } from '@jplag/model'

interface Excerpt {
  file: string
  start: number
  end: number
  lastTokenStart: number
  displayStart: number
}

export interface ReorderedSource {
  files: Map<string, (number | undefined)[]>
  repeatedLines: Map<string, Set<number>>
  tokens: ComparisonToken[]
}

/** Shows original lines in the order in which the final stream visits them. */
export function reorderSource(
  files: ComparisonSubmissionFile[],
  tokens: ComparisonToken[] | undefined
): ReorderedSource | undefined {
  if (!tokens) return undefined

  const sourceLines = new Map(files.map((file) => [file.fileName, file.data.split(/\r?\n/)]))
  const excerpts = new Map<string, (number | undefined)[]>()
  let excerpt: Excerpt | undefined

  const reorderedTokens = tokens.map((token) => {
    const { region } = token
    if (token.fileEnd) excerpt = undefined
    if (!region || token.fileEnd) return token

    const { file, startLine, endLine, endColumn } = region
    const lines = sourceLines.get(file)
    const endPrefix = lines?.[endLine - 1]?.slice(0, endColumn - 1)
    // A region can end at the next declaration's indentation without covering
    // any of that declaration. Leave its line for the token that visits it.
    const endsBeforeCode =
      endColumn === 1 || (endLine > startLine && endPrefix !== undefined && !endPrefix.trim())
    const lastCoveredLine = endsBeforeCode ? endLine - 1 : endLine
    if (!lines || startLine < 1 || lastCoveredLine < startLine || lastCoveredLine > lines.length) {
      return { ...token, region: null }
    }

    let target = excerpts.get(file)
    if (!target) {
      target = []
      excerpts.set(file, target)
    }

    // A return to an earlier line starts a new excerpt. The same original line can
    // appear again, so token navigation uses the token index rather than the line.
    if (
      !excerpt ||
      excerpt.file !== file ||
      startLine < excerpt.lastTokenStart ||
      startLine > excerpt.end + 1
    ) {
      if (target.length) target.push(undefined)
      excerpt = {
        file,
        start: startLine,
        end: startLine - 1,
        lastTokenStart: startLine,
        displayStart: target.length + 1
      }
    }
    for (let line = excerpt.end + 1; line <= lastCoveredLine; line++) {
      target.push(line)
    }
    excerpt.end = Math.max(excerpt.end, lastCoveredLine)
    excerpt.lastTokenStart = startLine

    const offset = excerpt.displayStart - excerpt.start
    return {
      ...token,
      region: {
        ...region,
        startLine: startLine + offset,
        endLine: endLine + offset,
        endColumn: endsBeforeCode ? 1 : endColumn
      }
    }
  })

  if (!excerpts.size) return undefined

  const repeatedLines = new Map<string, Set<number>>()
  for (const [file, lines] of excerpts) {
    const firstOccurrence = new Map<number, number>()
    const repeats = new Set<number>()
    for (const [index, originalLine] of lines.entries()) {
      if (originalLine === undefined) continue
      const first = firstOccurrence.get(originalLine)
      if (first === undefined) {
        firstOccurrence.set(originalLine, index + 1)
      } else {
        repeats.add(first)
        repeats.add(index + 1)
      }
    }
    if (repeats.size) repeatedLines.set(file, repeats)
  }

  return { files: excerpts, repeatedLines, tokens: reorderedTokens }
}
