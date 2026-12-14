# Contributing to AMARadio

Thank you for your interest in contributing to AMARadio. Bug reports, feature suggestions, accessibility feedback, and pull requests are welcome.

## Getting Started

1. Fork the repository and clone your fork locally.
2. Open the project in Android Studio and let Gradle sync dependencies.
3. Create a feature or bugfix branch from the default branch before making changes.

## Reporting Issues

- Submit **one issue per bug or feature request**. Do not bundle multiple unrelated problems or suggestions into a single collection issue.
- Write issues in English with clear steps to reproduce (for bugs) or a concise description of the expected behavior.

## Making Changes

- Keep changes focused, clean, and scoped to a single issue or feature. If you are working on two unrelated changes, open two separate pull requests instead of combining them.
- Provide all new or modified UI strings in **English only** (`values/strings.xml`). Do not include translations for other languages in pull requests unless explicitly requested.
- Test your changes across relevant screen sizes, Android versions, and build variants.
- Respect accessibility guidelines (such as TalkBack and screen-reader navigation) and avoid introducing bloat, ads, trackers, or unnecessary third-party dependencies.
- Write clear, descriptive commit messages in English.

## AI Usage and Commit Trailers

Using AI tools to assist with coding, debugging, refactoring, or documentation is allowed, provided you review and verify every line of code and take full responsibility for your submission.

Do **not** include `Co-Authored-By: Claude` (or similar AI attribution trailers) in commits or pull requests. This project does not promote or advertise Claude or AI vendors in commit history or contributor lists. If an AI tool or CLI adds such a trailer automatically, remove it before committing or pushing.

## Review Process and Submitting a Pull Request

1. Ensure your branch is up to date and builds cleanly without errors.
2. Provide a clear summary in English of what changed and why, referencing the related issue.
3. Every pull request undergoes a manual code review followed by a final AI-assisted check before merging.
