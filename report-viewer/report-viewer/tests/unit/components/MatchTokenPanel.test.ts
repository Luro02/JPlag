// @vitest-environment jsdom
import { enableAutoUnmount, mount } from '@vue/test-utils'
import { afterEach, expect, it } from 'vitest'
import type { ComparisonToken, Match } from '@jplag/model'
import MatchTokenPanel from '../../../src/components/MatchTokenPanel.vue'
import { getMatchTokenRows } from '../../../src/components/matchTokenRows'

enableAutoUnmount(afterEach)

const firstFileName = 'A.java'
const secondFileName = 'B.java'
const start = { tokenListIndex: 0, line: 1, column: 0 }
const match: Match = {
  firstFileName,
  secondFileName,
  startInFirst: start,
  startInSecond: start,
  endInFirst: { ...start, tokenListIndex: 2 },
  endInSecond: { ...start, tokenListIndex: 2 },
  lengthOfFirst: 3,
  lengthOfSecond: 3,
  colorIndex: 0,
  tiles: [
    { startOfFirst: 0, startOfSecond: 0, length: 1 },
    { startOfFirst: 2, startOfSecond: 2, length: 1 }
  ]
}

function tokens(file: string, types: string[]): ComparisonToken[] {
  return types.map((type, index) => ({
    type,
    index,
    correspondenceKey: index,
    fileEnd: false,
    region: { file, startLine: index + 1, endLine: index + 1, startColumn: 1, endColumn: 2 }
  }))
}

const firstTokens = tokens(firstFileName, ['METHOD_BEGIN', 'ASSERT', 'METHOD_END'])
const secondTokens = tokens(secondFileName, ['METHOD_BEGIN', 'ASSIGNMENT', 'METHOD_END'])

it('reveals only the source of an unpaired token between exact tiles', async () => {
  const rows = getMatchTokenRows(match, firstTokens, secondTokens)!
  const panel = mount(MatchTokenPanel, { props: { match, names: ['A', 'B'], rows } })
  const assertion = panel.get('button[aria-label^="ASSERT,"]')
  expect(assertion.element.closest('tr')?.textContent?.trim()).toBe('ASSERT')

  await assertion.trigger('click')

  expect(panel.emitted('reveal')).toEqual([[[firstTokens[1].region, undefined]]])
})

it('omits token rows when a match refers to tokens past the end of either stream', () => {
  const outOfBounds = {
    ...match,
    endInSecond: { ...start, tokenListIndex: 1_000_000_000 },
    lengthOfSecond: 1_000_000_001
  }
  expect(getMatchTokenRows(outOfBounds, firstTokens, secondTokens)).toBeUndefined()
})

it('omits token rows when the tiles cross', () => {
  const crossing = {
    ...match,
    tiles: [
      { startOfFirst: 0, startOfSecond: 2, length: 1 },
      { startOfFirst: 2, startOfSecond: 0, length: 1 }
    ]
  }
  expect(getMatchTokenRows(crossing, firstTokens, secondTokens)).toBeUndefined()
})
