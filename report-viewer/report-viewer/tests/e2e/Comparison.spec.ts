import { test, expect, Page } from '@playwright/test'
import { readFile } from 'node:fs/promises'
import JSZip from 'jszip'
import type { ComparisonToken, ReportFormatMatch } from '@jplag/model'
import { uploadFile } from './TestUtils'

test('Test comparison table and comparison view', async ({ page }) => {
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

async function openComparisonArchive(page: Page, archive: JSZip) {
  const body = await archive.generateAsync({ type: 'nodebuffer' })
  await page.route('**/results.jplag', (route) =>
    route.fulfill({ body, contentType: 'application/zip' })
  )
  await page.goto('/comparison/0/1')
}
