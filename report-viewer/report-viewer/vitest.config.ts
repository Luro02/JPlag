import { fileURLToPath } from 'node:url'
import { defineConfig, mergeConfig } from 'vite'
import { configDefaults } from 'vitest/config'
import vue from '@vitejs/plugin-vue'
import baseVitestConfig from '../base.vitest.config'

export default mergeConfig(
  baseVitestConfig,
  defineConfig({
    plugins: [vue()],
    resolve: {
      // Mount workspace components with the same Vue runtime used by the shared test utilities.
      alias: [
        {
          find: /^vue$/,
          replacement: fileURLToPath(new URL('../node_modules/vue/index.js', import.meta.url))
        }
      ]
    },
    test: {
      exclude: [...configDefaults.exclude, 'tests/e2e/*', 'src/views', 'src/viewWrapper']
    }
  })
)
