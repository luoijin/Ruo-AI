## Changelog

## Summary

{{Outcome and purpose of the PR. Describe the important user or system behavior, including when it takes effect.}}

{{A second paragraph for a key lifecycle or recovery detail, if needed.}}

## What is {{system_or_product}}?

{{Optional: briefly explain an unfamiliar integration, distinguish the host from related models or services, and link authoritative documentation. Remove this section when unnecessary.}}

## Changes

- {{Group the principal implementation changes by behavior or responsibility.}}
- {{Explain noteworthy state, data, hook, or dependency decisions.}}
- {{Mention packaging, tests, and documentation changes that matter to review.}}

## Validation

- Automated: {{Commands or suites run, with observed counts and results.}}
- Manual or real-environment acceptance: {{Environment and observed behavior, when performed.}}
- Scope: {{Important cases covered, or checks retained from earlier work but not repeated.}}

{{Optional: identify raw logs, credentials, local configuration, backups, or other sensitive artifacts excluded from the PR when relevant.}}

## {{specific_regression_fix_title}}

{{Optional: describe the failure mode, correction, reproducing checks, result before and after, and files or hosts affected. Remove this section when there is no focused fix.}}

## Compatibility and limitations

- {{Supported or validated versions and required dependencies.}}
- {{Known trigger timing, unsupported cases, degraded behavior, or upgrade assumptions.}}

## Isolation and safety

{{State relevant credential, cross-application, storage, diagnostic, and background-process boundaries that the changes and verification support. Avoid generic safety claims.}}

## Documentation

- {{Link changed documentation or state that no documentation changed.}}
