# Maintaining the CTS fork

The maintained app lives on [cts-tile](https://github.com/Matchout/MiuiBackGestureHook/tree/cts-tile).
The default branch owns the upstream comparison and the shared [build workflow](../.github/workflows/cts-build.yml).
Both branches use the same test and package checks.

| Trigger | Result |
| --- | --- |
| Daily at 01:17 UTC, a maintenance workflow change, or a manual run on main with an empty SHA | Compare the upstream main branch with cts-tile. Read the run summary for both revisions and the incoming commit count. |
| Manual run on main with the current 40-character upstream SHA | Test a temporary integration in the runner if there are incoming commits. No signature or push. |
| Pull request targeting cts-tile | Test and compile the proposed result without the signing secret. |
| Push to cts-tile | Clean, run unit tests, validate Release and sign on a separate runner. Download the signed APK from the run. |

## Reviewing an update

1. Open [Actions](https://github.com/Matchout/MiuiBackGestureHook/actions/workflows/main.yml) and review the comparison. Inspect changes to the build, permissions, gesture policy and native code before testing.
2. For an approved preview, choose main and paste the upstream SHA. A changed tip or merge conflict stops the preview. A successful preview leaves both branches untouched.
3. Before integration, preserve the current CTS commit and its signed APK. Recheck both revisions, prepare the reviewed changes on a separate branch and open a pull request targeting cts-tile. Rerun checks if either side changed.
4. Review the changed files and the test summary before merging. Only the resulting cts-tile push is eligible for release signing. Retain the run URL, source SHA, version code and APK digest.

## Release checks

The starting suite has 149 JVM cases across 27 classes. A missing suite, skipped case or failed test blocks signing. Review any intentional test consolidation before changing these minimums. The tile and autofill checks inspect source structure. They cannot reproduce live input.

| Device check | Expected result |
| --- | --- |
| Ordinary app and keyboard | A cancelled swipe stays in place. A completed swipe dismisses the keyboard or navigates once. |
| Home and Recents | Open a task, return Home and switch tasks. No duplicate Back, stuck indicator or frozen animation. |
| Bitwarden autofill | Open autofill from a login field, swipe back and repeat after using Recents. Focus returns to the calling app. |
| Circle to Search | Verify the tile with the current setting, then restore that setting. Check the existing long-press behavior. |
| LSPosed | Verify the five intended scopes, API-102 initialization and absence of new SystemUI or launcher crashes. |

Follow [AGENTS.md](../AGENTS.md) for device deployment and whole-APK recovery. Keep the original 188 build at [rollback/cts-autofill-188](https://github.com/Matchout/MiuiBackGestureHook/tree/rollback/cts-autofill-188) as a fallback. Android can reject a lower version code even with the same certificate. For a forward rollback, rebuild the known-good source on a reviewed commit with a sufficient Git commit count and the same signing identity.
