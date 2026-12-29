const { createRequire } = require("node:module");
const { chromium } = createRequire(require.resolve("../apps/desktop/package.json"))(
  "playwright-core",
);
const assert = require("node:assert/strict");
(async () => {
  const browser = await chromium.connectOverCDP("http://127.0.0.1:19279");
  try {
    const page = browser
      .contexts()[0]
      .pages()
      .find((p) => p.url().endsWith("tokens/index.html"));
    assert.ok(page);
    await page.locator('[data-do="register"]').waitFor({ state: "visible", timeout: 10000 });
    assert.ok(await page.locator('[data-do="login"]').isEnabled());
    assert.equal(await page.evaluate(() => typeof window.account?.action), "function");
    assert.equal(await page.evaluate(() => typeof window.require), "undefined");
    assert.equal(
      await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
      true,
    );
    console.log("Packaged Windows desktop opened the isolated Drupal login window.");
  } finally {
    await browser.close();
  }
})().catch((err) => {
  console.error(err.message);
  process.exit(1);
});
