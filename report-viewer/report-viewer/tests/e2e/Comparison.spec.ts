import { test, expect, Page } from '@playwright/test'
import { readFile } from 'node:fs/promises'
import JSZip from 'jszip'
import type { ComparisonToken, ReportFormatMatch } from '@jplag/model'
import { uploadFile } from './TestUtils'

test('Test comparison table and comparsion view', async ({ page }) => {
  await uploadFile('progpedia-report.jplag', page)

  // check for elements in average similarity table
  await page.getByPlaceholder('Filter/Unhide Comparisons').fill('Lazy')
  const comparisonTableAverageSorted = await page.getByText(/Cluster [0-9]/).textContent()
  expect(comparisonTableAverageSorted).toContain('101Gray WolfLazy Bobcat')

  const tableHeader = page.getByText('Submissions in ComparisonSimilarity')
  await tableHeader.getByText('MAX', { exact: true }).click()
  // check for elements in maximum similarity table
  await page.getByPlaceholder('Filter/Unhide Comparisons').fill('Lazy')
  const comparisonTableMaxSorted = await page.getByText(/Cluster [0-9]/).textContent()
  expect(comparisonTableMaxSorted).toContain('102Gray WolfLazy Bobcat')

  await page.getByPlaceholder('Filter/Unhide Comparisons').fill('')
  // move mouse to avoid hover effects
  await page.mouse.move(0, 0)
  await page.waitForTimeout(200)
  await page.getByText('Anonymize All').click()
  // check for elements being hidden
  const comparisonTableOverviewHidden = await page.getByText('Cluster 1').textContent()
  expect(comparisonTableOverviewHidden).toMatch(/1anon[0-9]+anon[0-9]+/)
  expect(comparisonTableOverviewHidden).toMatch(/3anon[0-9]+anon[0-9]+/)
  expect(comparisonTableOverviewHidden).toMatch(/4anon[0-9]+anon[0-9]+/)

  await page.getByPlaceholder('Filter/Unhide Comparisons').fill('Lazy Bobcat')
  // check for elements being unhidden and filtered
  const comparisonTableOverviewFiltered = await page.getByText(/Cluster [0-9]/).textContent()
  expect(comparisonTableOverviewFiltered).toMatch(/[0-9]+anon[0-9]+Lazy Bobcat/)
  expect(comparisonTableOverviewFiltered).toMatch(/[0-9]+Lazy Bobcatanon[0-9]+/)

  await page.getByText('Anonymize All').click()
  await page.getByText('Show All').click()
  await page.getByPlaceholder('Filter/Unhide Comparisons').fill('Lazy')
  // go to comparison page
  await page.getByText('102Gray WolfLazy Bobcat').click()
  await page.waitForURL(/\/comparison\/.*/)
  await expect(page.getByRole('button', { name: 'Align with token stream' })).toHaveCount(0)

  // check for elements in comparison page
  const submissionName1 = 'Gray Wolf'
  const submissionName2 = 'Lazy Bobcat'
  const fileName1 = 'Sociologia.java'
  const fileName2 = 'Daa_sociologia.java'
  const content1 = 'class Aluno'
  const content2 = 'class Node'

  const bodyComparison = await page.locator('body').textContent()
  expect(bodyComparison).toMatch(/Average Similarity:[0-9]{2}.[0-9]{2}%/)
  expect(bodyComparison).toMatch(new RegExp(`Similarity ${submissionName1}:[0-9]{2}.[0-9]{2}%`))
  expect(bodyComparison).toMatch(new RegExp(`Similarity ${submissionName2}:[0-9]{2}.[0-9]{2}%`))

  expect(bodyComparison).toMatch(new RegExp(`${fileName1} - ${fileName2}:[0-9]+`))
  expect(bodyComparison).toContain(`${submissionName1}/${fileName1}`)
  expect(bodyComparison).toContain(`${submissionName2}/${fileName2}`)

  // check for being able to hide and unhide elements
  expect(await isCodeVisible(page, content1)).toBe(true)
  await page.getByText(`${submissionName1}/${fileName1}`).click()
  expect(await isCodeVisible(page, content1)).toBe(false)
  await page.getByText(`${submissionName1}/${fileName1}`).click()
  expect(await isCodeVisible(page, content1)).toBe(true)

  // unhide elements by clicking match list
  expect(await isCodeVisible(page, content2)).toBe(true)
  await page.getByText(`${submissionName1}/${fileName1}`).click()
  await page.getByText(`${submissionName2}/${fileName2}`).click()
  expect(await isCodeVisible(page, content2)).toBe(false)
  await page.getByText(`${fileName1} - ${fileName2}:`).first().click()
  await page.waitForTimeout(1000)
  expect(await isCodeVisible(page, content2)).toBe(true)
})

async function isCodeVisible(page: Page, codePart: string) {
  return await page.locator('pre', { hasText: codePart }).first().isVisible()
}

test('A match opens token inspection with keyboard navigation back to the source', async ({
  page
}) => {
  await uploadFile('folderSingleRoot-report.jplag', page)
  await page.getByText(/1(?:01|10)/).click()
  await page.waitForURL(/\/comparison\/.*/)

  const match = page.getByRole('button', { name: /\.java - .*\.java/ }).first()
  await match.press('Enter')
  const strip = page.getByRole('region', { name: 'Match tokens' })
  const pair = strip
    .getByRole('row')
    .filter({ has: page.getByRole('button', { name: /exact match/ }) })
    .first()
  const firstToken = pair.getByRole('button').first()
  const pairedToken = pair.getByRole('button').last()

  await expect(firstToken).toBeFocused()
  const panes = [
    page.getByRole('region', { name: 'Files of 0:' }),
    page.getByRole('region', { name: 'Files of 1:' })
  ]
  for (const pane of panes) {
    await pane.getByText('Collapse All', { exact: true }).click()
  }
  await firstToken.press('ArrowRight')
  await expect(pairedToken).toBeFocused()
  for (const pane of panes) {
    const mark = pane.locator('mark.token-source-highlight')
    await expect(mark).toHaveText('package')
    await expect(mark).toBeInViewport({ ratio: 1 })
  }

  await pairedToken.press('Escape')
  await expect(strip).toBeHidden()
  await expect(match).toBeFocused()
})

test('Moving between paired chips keeps the source preview in place', async ({ page }) => {
  await uploadFile('folderSingleRoot-report.jplag', page)
  await page.getByText(/1(?:01|10)/).click()
  await page
    .getByRole('button', { name: /\.java - .*\.java/ })
    .first()
    .click()

  const strip = page.getByRole('region', { name: 'Match tokens' })
  await strip
    .getByRole('button', { name: /^J_PACKAGE,/ })
    .first()
    .click()
  const importPair = strip
    .getByRole('row')
    .filter({ has: page.getByRole('button', { name: /^J_IMPORT,/ }) })
    .first()
  const first = importPair.getByRole('button').first()
  const counterpart = importPair.getByRole('button').last()
  await first.hover()
  const marks = page.locator('mark.token-source-highlight')
  await expect(marks).toHaveText(['import', 'import'])

  const left = (await first.boundingBox())!
  const right = (await counterpart.boundingBox())!
  await page.mouse.move((left.x + left.width + right.x) / 2, left.y + left.height / 2)
  await expect(marks).toHaveText(['import', 'import'])
  await page.getByRole('heading', { name: /Comparison:/ }).hover()
  await expect(marks).toHaveText(['package', 'package'])
})

test('A source highlight fills gaps between paired tokens and stops at an unpaired token', async ({
  page
}) => {
  const archive = await JSZip.loadAsync(
    await readFile(new URL('./assets/folderSingleRoot-report.jplag', import.meta.url))
  )
  const comparisonPath = 'comparisons/0-1.json'
  const report: { matches: ReportFormatMatch[] } = JSON.parse(
    await archive.file(comparisonPath)!.async('string')
  )

  // Place two tokens from one tile and an unpaired token on the same line.
  const sourcePath = 'files/0/CliOptions.java'
  const lines = (await archive.file(sourcePath)!.async('string')).split(/\r?\n/)
  const tokenPath = 'tokens/0.json'
  const tokens: ComparisonToken[] = JSON.parse(await archive.file(tokenPath)!.async('string'))
  const sourceLines = [lines[0], lines[2], lines[4]]
  const indentation = '    '
  const gap = ' /* shared text */ '
  const joined = indentation + sourceLines.slice(0, 2).join(gap) + ' ' + sourceLines[2]
  for (const [index, source] of sourceLines.entries()) {
    const startColumn = joined.indexOf(source) + 1
    tokens[index].region = {
      ...tokens[index].region!,
      startLine: 1,
      endLine: 1,
      startColumn,
      endColumn: startColumn + source.length
    }
  }
  lines[0] = joined
  lines[2] = lines[4] = ''
  archive.file(sourcePath, lines.join('\n'))
  archive.file(tokenPath, JSON.stringify(tokens))

  const match = report.matches[0]
  match.endInFirst = { line: 1, column: tokens[1].region!.endColumn - 1, tokenListIndex: 1 }
  match.endInSecond = { line: 3, column: 6, tokenListIndex: 1 }
  match.lengthOfFirst = match.lengthOfSecond = 2
  match.tiles = [{ ...match.tiles![0], length: 2 }]
  archive.file(comparisonPath, JSON.stringify(report))

  await openComparisonArchive(page, archive)

  const pane = page.getByRole('region', { name: 'Files of 0:' })
  const strip = page.getByRole('region', { name: 'Match tokens' })
  const line = pane.locator('pre').filter({ hasText: 'shared text' })
  await line.click({ position: { x: 2, y: 5 } })
  await expect(strip).toBeHidden()
  await line.getByText(sourceLines[2], { exact: true }).click()
  await expect(strip).toBeHidden()
  await line.getByText(gap.trim(), { exact: true }).click()
  await expect(strip).toBeVisible()
})

test('A source highlight bridges lines within a tile and stops between tiles', async ({ page }) => {
  const archive = await JSZip.loadAsync(
    await readFile(new URL('./assets/folderSingleRoot-report.jplag', import.meta.url))
  )
  const comparisonPath = 'comparisons/0-1.json'
  const report: { matches: ReportFormatMatch[] } = JSON.parse(
    await archive.file(comparisonPath)!.async('string')
  )
  const match = report.matches[0]
  match.tiles = [
    { startOfFirst: 0, startOfSecond: 0, length: 2 },
    { startOfFirst: 3, startOfSecond: 3, length: match.lengthOfFirst - 3 }
  ]
  archive.file(comparisonPath, JSON.stringify(report))

  // Move the unpaired import before both tiles in source order. The other
  // imports keep their order and the gap between the tiles has no token region.
  const sourcePath = 'files/0/CliOptions.java'
  const lines = (await archive.file(sourcePath)!.async('string')).split(/\r?\n/)
  const tokenPath = 'tokens/0.json'
  const tokens: ComparisonToken[] = JSON.parse(await archive.file(tokenPath)!.async('string'))
  const unpairedImport = lines[4]
  lines[4] = '// Between tiles'
  lines[1] = '// Within a tile'
  lines.unshift(unpairedImport)
  for (const token of tokens) {
    if (!token.region) continue
    token.region.startLine++
    token.region.endLine++
  }
  tokens[2].region!.startLine = tokens[2].region!.endLine = 1
  archive.file(sourcePath, lines.join('\n'))
  archive.file(tokenPath, JSON.stringify(tokens))

  await openComparisonArchive(page, archive)

  const pane = page.getByRole('region', { name: 'Files of 0:' })
  const strip = page.getByRole('region', { name: 'Match tokens' })
  await pane.getByText('// Between tiles', { exact: true }).click()
  await expect(strip).toBeHidden()
  await pane.getByText('// Within a tile', { exact: true }).click()
  await expect(strip).toBeVisible()
})

test('A source click selects the match whose reordered token is on that line', async ({ page }) => {
  const archive = await JSZip.loadAsync(
    await readFile(new URL('./assets/folderSingleRoot-report.jplag', import.meta.url))
  )
  const comparisonPath = 'comparisons/0-1.json'
  const report: { matches: ReportFormatMatch[] } = JSON.parse(
    await archive.file(comparisonPath)!.async('string')
  )
  const original = report.matches[0]
  const tokenPath = 'tokens/0.json'
  const tokens: ComparisonToken[] = JSON.parse(await archive.file(tokenPath)!.async('string'))

  // The first match starts at the package and ends at the second import in source order.
  // The first import lies inside that bounding range but belongs to the second match.
  const firstImport = tokens[1].region!
  const secondImport = tokens[2].region!
  tokens[1].region = secondImport
  tokens[2].region = firstImport
  archive.file(tokenPath, JSON.stringify(tokens))
  report.matches = [
    {
      ...original,
      endInFirst: {
        line: secondImport.endLine,
        column: secondImport.endColumn - 1,
        tokenListIndex: 1
      },
      endInSecond: { line: 3, column: 6, tokenListIndex: 1 },
      lengthOfFirst: 2,
      lengthOfSecond: 2,
      tiles: [{ startOfFirst: 0, startOfSecond: 0, length: 2 }]
    },
    {
      ...original,
      startInFirst: { line: firstImport.startLine, column: 0, tokenListIndex: 2 },
      endInFirst: {
        line: firstImport.endLine,
        column: firstImport.endColumn - 1,
        tokenListIndex: 2
      },
      startInSecond: { line: 4, column: 0, tokenListIndex: 2 },
      endInSecond: { line: 4, column: 6, tokenListIndex: 2 },
      lengthOfFirst: 1,
      lengthOfSecond: 1,
      tiles: [{ startOfFirst: 2, startOfSecond: 2, length: 1 }]
    }
  ]
  archive.file(comparisonPath, JSON.stringify(report))

  // The opposite pane has a legacy range but no display region for that import.
  const secondTokenPath = 'tokens/1.json'
  const secondTokens: ComparisonToken[] = JSON.parse(
    await archive.file(secondTokenPath)!.async('string')
  )
  secondTokens[2].region = null
  archive.file(secondTokenPath, JSON.stringify(secondTokens))
  await openComparisonArchive(page, archive)

  const firstPane = page.getByRole('region', { name: 'Files of 0:' })
  const strip = page.getByRole('region', { name: 'Match tokens' })
  const firstImportLine = firstPane.locator('pre').filter({ hasText: 'import java.io.File;' })
  await firstImportLine.getByText('import', { exact: true }).click()
  await expect(strip.getByRole('button', { name: /^J_IMPORT,/ }).first()).toBeVisible()
  await expect(strip.getByRole('button', { name: /^J_PACKAGE,/ })).toHaveCount(0)

  await strip.getByRole('button', { name: 'Close match tokens' }).click()
  const secondPane = page.getByRole('region', { name: 'Files of 1:' })
  const secondImportLine = secondPane.locator('pre').filter({ hasText: 'SECTION_KEY_OPTION_LIST;' })
  await secondImportLine.getByText('import', { exact: true }).click()
  await expect(strip).toBeVisible()
})

test('A pane can show source in final token order without a report extension', async ({ page }) => {
  const archive = await JSZip.loadAsync(
    await readFile(new URL('./assets/folderSingleRoot-report.jplag', import.meta.url))
  )
  // The matcher visits the first import before the package in both submissions.
  for (const id of [0, 1]) {
    const path = `tokens/${id}.json`
    const tokens: ComparisonToken[] = JSON.parse(await archive.file(path)!.async('string'))
    const [packageToken, importToken] = tokens
    tokens[0] = { ...importToken, index: 0 }
    tokens[1] = { ...packageToken, index: 1 }
    archive.file(path, JSON.stringify(tokens))
  }
  await openComparisonArchive(page, archive)

  const firstPane = page.getByRole('region', { name: 'Files of 0:' })
  const secondPane = page.getByRole('region', { name: 'Files of 1:' })
  const toggle = firstPane.getByRole('button', { name: 'Align with token stream' })
  const otherToggle = secondPane.getByRole('button', { name: 'Align with token stream' })
  const tooltip = page.getByRole('tooltip').filter({ hasText: 'Align with token stream' })
  await toggle.hover()
  await expect(tooltip).toBeVisible()
  await page.getByRole('heading', { name: 'Files of 0:' }).hover()
  await expect(tooltip).toBeHidden()

  const packageOrImport = firstPane
    .locator('pre')
    .filter({ hasText: /package de\.jplag|import java\.io\.File/ })
  await expect(packageOrImport.first()).toHaveText('package de.jplag.cli;')
  await page
    .getByRole('button', { name: /\.java - .*\.java/ })
    .first()
    .click()

  const strip = page.getByRole('region', { name: 'Match tokens' })
  await strip
    .getByRole('button', { name: /^J_PACKAGE,/ })
    .first()
    .click()
  await toggle.focus()
  await expect(tooltip).toBeVisible()
  await toggle.press('Enter')
  await expect(toggle).toHaveAttribute('aria-pressed', 'true')
  await expect(otherToggle).toHaveAttribute('aria-pressed', 'false')
  await expect(packageOrImport.first()).toHaveText('import java.io.File;')
  await expect(firstPane.locator('mark.token-source-highlight')).toHaveText('package')
  await expect(strip).toBeVisible()

  await toggle.click()
  await expect(packageOrImport.first()).toHaveText('package de.jplag.cli;')
  await expect(firstPane.locator('mark.token-source-highlight')).toHaveText('package')
})

test('Token navigation distinguishes two visits to the same original source line', async ({
  page
}) => {
  const archive = await JSZip.loadAsync(
    await readFile(new URL('./assets/folderSingleRoot-report.jplag', import.meta.url))
  )
  for (const id of [0, 1]) {
    const path = `tokens/${id}.json`
    const tokens: ComparisonToken[] = JSON.parse(await archive.file(path)!.async('string'))
    // A later token on the package line has the same source region as the first.
    tokens[2] = { ...tokens[2], type: tokens[0].type, region: tokens[0].region }
    archive.file(path, JSON.stringify(tokens))
  }
  await openComparisonArchive(page, archive)

  const pane = page.getByRole('region', { name: 'Files of 0:' })
  await pane.getByRole('button', { name: 'Align with token stream' }).click()
  const visits = pane.locator('pre').filter({ hasText: 'package de.jplag.cli;' })
  await expect(visits).toHaveCount(2)

  await visits.last().getByText('package', { exact: true }).click()
  const strip = page.getByRole('region', { name: 'Match tokens' })
  const laterToken = strip.getByRole('button', { name: /^J_PACKAGE, token 2,/ }).first()
  await laterToken.click()
  await expect(visits.last().locator('mark')).toHaveText('package')
  await expect(visits.first().locator('mark')).toHaveCount(0)

  const firstToken = strip.getByRole('button', { name: /^J_PACKAGE, token 0,/ }).first()
  await firstToken.click()
  await expect(visits.first().locator('mark')).toHaveText('package')
  await expect(visits.last().locator('mark')).toHaveCount(0)
})

test('A range with missing token locations cannot claim unrelated text in token order', async ({
  page
}) => {
  const archive = await JSZip.loadAsync(
    await readFile(new URL('./assets/folderSingleRoot-report.jplag', import.meta.url))
  )
  const comparisonPath = 'comparisons/0-1.json'
  const report: { matches: ReportFormatMatch[] } = JSON.parse(
    await archive.file(comparisonPath)!.async('string')
  )
  const original = report.matches[0]
  const importStart = { line: 3, column: 0, tokenListIndex: 1 }
  const importEnd = { line: 3, column: 6, tokenListIndex: 1 }
  report.matches = [
    {
      ...original,
      endInFirst: { line: 1, column: 7, tokenListIndex: 0 },
      endInSecond: { line: 1, column: 7, tokenListIndex: 0 },
      lengthOfFirst: 1,
      lengthOfSecond: 1,
      tiles: [{ startOfFirst: 0, startOfSecond: 0, length: 1 }]
    },
    {
      ...original,
      startInFirst: importStart,
      endInFirst: importEnd,
      startInSecond: importStart,
      endInSecond: importEnd,
      lengthOfFirst: 1,
      lengthOfSecond: 1,
      tiles: [{ startOfFirst: 1, startOfSecond: 1, length: 1 }]
    }
  ]
  archive.file(comparisonPath, JSON.stringify(report))

  // Removing the first import location from the report puts the next, unpaired
  // import at display line 3. The legacy range for the missing token is also line 3.
  const path = 'tokens/0.json'
  const tokens: ComparisonToken[] = JSON.parse(await archive.file(path)!.async('string'))
  tokens[1].region = null
  archive.file(path, JSON.stringify(tokens))
  await openComparisonArchive(page, archive)

  const pane = page.getByRole('region', { name: 'Files of 0:' })
  const strip = page.getByRole('region', { name: 'Match tokens' })
  const originalImport = pane.locator('pre').filter({ hasText: 'import java.io.File;' })
  await originalImport.getByText('import', { exact: true }).click()
  await expect(strip).toBeVisible()
  await strip.getByRole('button', { name: 'Close match tokens' }).click()

  await pane.getByRole('button', { name: 'Align with token stream' }).click()
  await expect(originalImport).toHaveCount(0)
  await pane.locator('pre').filter({ hasText: 'import de.jplag.Language;' }).click()
  await expect(strip).toBeHidden()
})

test('A repeated source line keeps an unpaired token clear on every visit', async ({ page }) => {
  const archive = await JSZip.loadAsync(
    await readFile(new URL('./assets/folderSingleRoot-report.jplag', import.meta.url))
  )
  const sourcePath = 'files/0/CliOptions.java'
  const lines = (await archive.file(sourcePath)!.async('string')).split(/\r?\n/)
  const unpairedText = '/* unpaired source */'
  const startColumn = lines[0].length + 2
  lines[0] += ' ' + unpairedText
  archive.file(sourcePath, lines.join('\n'))

  const tokenPath = 'tokens/0.json'
  const tokens: ComparisonToken[] = JSON.parse(await archive.file(tokenPath)!.async('string'))
  tokens[2].region = {
    ...tokens[0].region!,
    startColumn,
    endColumn: startColumn + unpairedText.length
  }
  archive.file(tokenPath, JSON.stringify(tokens))
  const comparisonPath = 'comparisons/0-1.json'
  const report: { matches: ReportFormatMatch[] } = JSON.parse(
    await archive.file(comparisonPath)!.async('string')
  )
  const match = report.matches[0]
  match.tiles = [
    { startOfFirst: 0, startOfSecond: 0, length: 2 },
    { startOfFirst: 3, startOfSecond: 3, length: match.lengthOfFirst - 3 }
  ]
  archive.file(comparisonPath, JSON.stringify(report))

  await openComparisonArchive(page, archive)
  const pane = page.getByRole('region', { name: 'Files of 0:' })
  await pane.getByRole('button', { name: 'Align with token stream' }).click()
  const occurrences = pane.getByText(unpairedText, { exact: true })
  await expect(occurrences).toHaveCount(2)
  await occurrences.first().click()
  await expect(page.getByRole('region', { name: 'Match tokens' })).toBeHidden()
})

test('A source excerpt preserves syntax colors when it ends inside a block comment', async ({
  page
}) => {
  const archive = await JSZip.loadAsync(
    await readFile(new URL('./assets/folderSingleRoot-report.jplag', import.meta.url))
  )
  const sourcePath = 'files/0/CliOptions.java'
  const lines = (await archive.file(sourcePath)!.async('string')).split(/\r?\n/)
  lines.splice(1, 3, '/* excerpt ends here', ' * omitted comment continuation', ' */')
  archive.file(sourcePath, lines.join('\n'))

  const tokenPath = 'tokens/0.json'
  const tokens: ComparisonToken[] = JSON.parse(await archive.file(tokenPath)!.async('string'))
  tokens[0].region = { ...tokens[0].region!, endLine: 3, endColumn: 1 }
  tokens[1].region = null
  archive.file(tokenPath, JSON.stringify(tokens))
  await openComparisonArchive(page, archive)

  const pane = page.getByRole('region', { name: 'Files of 0:' })
  const importLine = pane.locator('pre').filter({ hasText: 'import de.jplag.Language;' })
  await expect(importLine.locator('.hljs-keyword')).toHaveText('import')
  await pane.getByRole('button', { name: 'Align with token stream' }).click()
  await expect(pane.getByText('/* excerpt ends here', { exact: true })).toBeVisible()
  await expect(importLine.locator('.hljs-keyword')).toHaveText('import')
  await expect(pane.getByText('* omitted comment continuation', { exact: true })).toHaveCount(0)
})

test('A range ending at indentation does not show the next declaration early', async ({ page }) => {
  const archive = await JSZip.loadAsync(
    await readFile(new URL('./assets/folderSingleRoot-report.jplag', import.meta.url))
  )
  const sourcePath = 'files/0/CliOptions.java'
  const lines = (await archive.file(sourcePath)!.async('string')).split(/\r?\n/)
  lines[3] = '    static class Receipt {}'
  archive.file(sourcePath, lines.join('\n'))

  const tokenPath = 'tokens/0.json'
  const tokens: ComparisonToken[] = JSON.parse(await archive.file(tokenPath)!.async('string'))
  tokens[0].region = { ...tokens[0].region!, endLine: 4, endColumn: 5 }
  tokens[1].region = tokens[2].region
  tokens[2].region = {
    ...tokens[2].region!,
    startLine: 4,
    startColumn: 5,
    endLine: 4,
    endColumn: lines[3].length + 1
  }
  archive.file(tokenPath, JSON.stringify(tokens))
  await openComparisonArchive(page, archive)

  const pane = page.getByRole('region', { name: 'Files of 0:' })
  await pane.getByRole('button', { name: 'Align with token stream' }).click()
  await expect(
    pane.locator('pre').filter({ hasText: /import de.jplag.Language;|static class Receipt/ })
  ).toHaveText(['import de.jplag.Language;', 'static class Receipt {}'])
})

for (const selectToken of [false, true]) {
  const subject = selectToken ? 'the selected token' : 'the source being read'
  test(`Switching views keeps ${subject} at the same height`, async ({ page }) => {
    const archive = await JSZip.loadAsync(
      await readFile(new URL('./assets/folderSingleRoot-report.jplag', import.meta.url))
    )
    const sourcePath = 'files/0/CliOptions.java'
    const lines = (await archive.file(sourcePath)!.async('string')).split(/\r?\n/)
    const text = '// Reading position'
    const originalLine = lines.length + 101
    lines.push(...Array<string>(100).fill(''), text, ...Array<string>(100).fill(''))
    archive.file(sourcePath, lines.join('\n'))

    // The stream jumps to the reading position before visiting the imports.
    const path = 'tokens/0.json'
    const tokens: ComparisonToken[] = JSON.parse(await archive.file(path)!.async('string'))
    tokens[0].region!.endLine = originalLine - 65
    tokens[0].region!.endColumn = 1
    tokens[1].region = {
      ...tokens[1].region!,
      startLine: originalLine,
      startColumn: 1,
      endLine: originalLine,
      endColumn: text.length + 1
    }
    const lastRegion = tokens.findLast((token) => token.region)!.region!
    lastRegion.endLine = originalLine - 2
    lastRegion.endColumn = 1
    archive.file(path, JSON.stringify(tokens))
    await openComparisonArchive(page, archive)

    const pane = page.getByRole('region', { name: 'Files of 0:' })
    const line = pane.locator('pre').filter({ hasText: text })
    const strip = page.getByRole('region', { name: 'Match tokens' })
    if (selectToken) {
      await page
        .getByRole('button', { name: /\.java - .*\.java/ })
        .first()
        .click()
      await strip
        .getByRole('button', { name: /^J_IMPORT, token 1,/ })
        .first()
        .click()
    }

    await line.evaluate((element) => element.scrollIntoView({ block: 'center' }))
    await expect(line).toBeInViewport()
    const position = (await line.boundingBox())!.y
    const toggle = pane.getByRole('button', { name: 'Align with token stream' })
    // Dispatch activation without Playwright scrolling the toolbar into view first.
    await toggle.evaluate((button: HTMLButtonElement) => button.click())
    await expect(line).toBeInViewport()
    expect(Math.abs((await line.boundingBox())!.y - position)).toBeLessThan(2)
    if (selectToken) await expect(line.locator('mark')).toHaveText(text)
    else await expect(strip).toBeHidden()
    await toggle.evaluate((button: HTMLButtonElement) => button.click())
    await expect(line).toBeInViewport()
  })
}

async function openComparisonArchive(page: Page, archive: JSZip) {
  const body = await archive.generateAsync({ type: 'nodebuffer' })
  await page.route('**/results.jplag', (route) =>
    route.fulfill({ body, contentType: 'application/zip' })
  )
  await page.goto('/comparison/0/1')
}
