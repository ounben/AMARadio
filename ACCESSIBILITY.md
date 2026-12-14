# Accessibility

AMARadio is built so anyone can browse, play, record, and manage internet radio streams without friction. Everyone who listens to radio or contributes code, bug reports, or feedback should be able to use the app and participate in the project, including blind and low-vision users, older adults, and people who rely on screen readers or simple, predictable interfaces. This document covers what AMARadio prioritizes for accessibility, what is expected from contributors, how to report barriers, how issues are handled, who maintains accessibility, which environments are tested, known limitations, and how to suggest improvements.

## Priorities

AMARadio focuses on practical usability for real people rather than checklist claims. We do not claim formal standards conformance; instead, we treat accessible design as an ongoing engineering goal across everyday tasks such as finding stations, starting or stopping playback, using timers or recordings, and navigating screens.

We prioritize:
- **Screen reader navigation:** Clear focus order, readable labels, and predictable actions so blind and low-vision users can find and trigger controls without guessing what an unlabeled button or icon does.
- **Clarity and low clutter:** Plain labels, visible controls, and straightforward flows that remain easy to follow for users with visual or cognitive fatigue or less familiarity with complex interfaces.
- **Playback and control reliability:** Smooth media controls, lock-screen and notification access, and consistent behavior across phones, tablets, foldables, and external audio or cast targets.

## Contributor expectations

Changes to AMARadio must keep the app usable with assistive technology and avoid regressions in existing navigation or controls.

- **Test with screen readers:** When you add or change screens, buttons, lists, dialogs, or settings, test the flow with a screen reader (such as TalkBack or Jieshuo) and verify that focus moves logically and every interactive element announces a clear name and purpose.
- **Keep labels and states clear:** Make sure buttons, toggles, sliders, and status messages communicate what they do and whether something is selected, playing, or loading.
- **Avoid barriers from extra clutter:** Do not add unlabelled icons, hidden gestures without alternatives, or unnecessary visual noise that makes navigation harder.
- **Include proof of checks in pull requests:** For user-facing changes, describe what you tested in the pull request, including screen-reader behavior and any device or layout checks you ran. If you did not test with a screen reader, state that clearly instead of assuming it works.

## Reporting accessibility issues

If something in AMARadio gets in your way, please report it so it can be fixed. You do not need to share personal medical or disability details.

Open an issue on the project repository and include whatever context you can:
- **What you were trying to do:** For example, searching a station, setting a sleep timer or alarm, starting a recording, or changing a setting.
- **What happened vs. what you expected:** Describe the barrier in plain words, such as focus jumping away, a button not reading out, or a control being hard to reach.
- **Your setup:** Device model, Android version, app version, and any assistive technology or screen reader you used.
- **Optional attachments:** Screenshots or screen recordings are helpful when possible, but never required.

### Severity

Maintainers assign or confirm severity during triage so reporters do not have to guess:
- **High:** A barrier blocks a core task—such as playing a station, navigating main screens, or controlling playback—with no practical workaround for someone using assistive technology.
- **Medium:** A barrier makes a task awkward, slow, or confusing—such as an unclear label, awkward focus order, or a secondary screen with rough navigation—but users can still complete the task or use a workaround.
- **Low:** A minor polish issue—such as slightly repetitive wording or small spacing/layout friction—that does not stop someone from completing a task.

### How we respond

- **Acknowledgement and triage:** We aim to acknowledge accessibility issues and review their impact as part of regular repository triage.
- **Workarounds and updates:** Where an immediate fix takes longer, we share a workaround if one exists and post updates in the issue thread as progress happens.
- **Timelines:** Fix times depend on complexity, testing needs, and current maintenance capacity; high-impact barriers are prioritized ahead of routine polish.
- **Verifying fixes:** Once a fix is ready or released, we invite reporters to test it and confirm whether the barrier is resolved in their setup.

## Ownership and maintenance

Accessibility in AMARadio is maintained by the project maintainer (`ounben`) alongside community testers and contributors who report issues, test builds, and suggest improvements.

The maintainer reviews accessibility feedback as issues and pull requests arrive and checks screen-reader and usability behavior during ongoing feature work and releases. If maintenance responsibilities change or transfer in the future, ongoing accessibility tracking, open issues, and testing practices pass to the new maintainer or team alongside the repository.

## Supported environments

AMARadio targets Android devices and has been tested across several setups, while other combinations may have partial or unverified support:
- **Platforms and form factors:** Android phones, tablets, and foldable layouts.
- **Tested Android versions and devices:** Tested on Android 12, Android 13, Android 15, and Android 17 across daily and test devices; other Android versions or heavily customized vendor skins may behave differently.
- **Input and assistive technologies:** Touch input and Android screen readers including TalkBack and Jieshuo have been tested on key flows; other screen readers, switch devices, or external keyboards may have partial or untested behavior.

## Known limitations

Accessibility improvements in AMARadio are ongoing, and some barriers or edge cases remain:
- **Screen-reader quirks in complex or newly added views:** Some newer controls, lists, or custom pickers can still have rough focus order or verbose announcements until refined. When a control is hard to reach directly, navigating by list items or system headings/elements in your screen reader can sometimes help reach nearby actions.
- **Unevaluated device and screen-reader combinations:** Not every Android version, manufacturer skin, or assistive technology tool has been tested side by side. If you hit a snag on a specific setup, opening an issue with your device and screen-reader details helps track it.
- **What has been tested:** Core playback, station browsing, screen-reader navigation with TalkBack and Jieshuo, and layouts across multiple Android versions and screen sizes have been tested, but no claim is made that all possible barriers are absent.

## Feedback and improvements

If you spot a specific barrier in the app, report it using the steps under **Reporting accessibility issues** above.

If you have ideas to improve this accessibility statement, our testing habits, or how we welcome accessibility feedback, open an issue or discussion in the repository with your suggestions.
