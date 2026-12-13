import { expect, test } from './fixtures'

const DEV_SERVER = 'The dev server serves no policy; CI tests the production build.'

test('the built page has its Content Security Policy, which only lets it call the API', async ({
  page,
}) => {
  test.skip(!process.env.CI, DEV_SERVER)
  await page.goto('/')

  await expect(page.locator('meta[http-equiv="Content-Security-Policy"]')).toHaveAttribute(
    'content',
    /^default-src 'none';.* connect-src http:\/\/127\.0\.0\.1:8081;/,
  )
})

test('what the policy blocks is reported, so the other tests would fail on it', async ({
  page,
  securityPolicyViolations,
}) => {
  test.skip(!process.env.CI, DEV_SERVER)
  await page.goto('/')

  await page.evaluate(() => {
    const image = document.createElement('img')
    image.src = 'https://images.example/tracker.png'
    document.body.append(image)
  })

  await expect
    .poll(() => securityPolicyViolations)
    .toEqual(['img-src blocked https://images.example/tracker.png'])
  // Expected here: emptied so that this test passes.
  securityPolicyViolations.length = 0
})

test('a test whose page meets a blocked request fails', async ({
  page,
  securityPolicyViolations,
}) => {
  test.skip(!process.env.CI, DEV_SERVER)
  // Expected to fail: the fixture rejects the violation once the test ends.
  test.fail()
  await page.goto('/')

  await page.evaluate(() => {
    const image = document.createElement('img')
    image.src = 'https://images.example/tracker.png'
    document.body.append(image)
  })

  await expect.poll(() => securityPolicyViolations.length).toBe(1)
})
