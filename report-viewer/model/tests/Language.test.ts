import { expect, it } from 'vitest'
import { getLanguageParser, ParserLanguage } from '../src'

it('preserves the Java CPG parser identity', () => {
  expect(getLanguageParser('java-cpg')).toBe(ParserLanguage.JAVA_CPG)
})
