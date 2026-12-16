import { test } from "@playwright/test";

/**
 * Safety gates for tagged specs (docs/testing/execution-policy.md).
 * Call inside a `test.describe` body that carries the matching tag. The config's
 * grepInvert already excludes these tags by default; the gate also stops a spec
 * selected some other way (e.g. `--grep @mutate` without the env var).
 */

export function skipUnlessMutationAllowed() {
  test.skip(
    process.env.E2E_ALLOW_MUTATION !== "1",
    "@mutate writes app data: set E2E_ALLOW_MUTATION=1 and run on an ephemeral stack",
  );
}

export function skipUnlessMultiInstance() {
  test.skip(
    process.env.E2E_MULTI_INSTANCE !== "1",
    "@multi_instance needs several backend instances: set E2E_MULTI_INSTANCE=1",
  );
}
