# Native UI components

Screens compose reusable UI with data and callbacks. They do not access Calendar Provider, alarm services, or DataStore. `LiveViewModel` connects application operations, while fixture previews render the same `AppSurface` tree.

| Android source | Responsibility | Design reference |
| --- | --- | --- |
| `Theme.kt` | Semantic light/dark colors and bundled typography | `styles/tokens.css` |
| `Components.kt` | Flat panels, buttons, titles and labels | `components/primitives.js` |
| `ClockArtwork.kt` | Native clock mark | `icons.js` |
| `SettingsComponents.kt` | Settings groups/rows, choice rows, bounded dialog | `components/settings-list.js`, `components/dialogs.js` |
| `LeadTimePicker.kt` | Shared multi-select times and summaries | `components/lead-time-picker.js` |
| `CalendarComponents.kt` | Calendar cards, selection, access card, settings dialog | `components/calendar-card.js`, `components/calendar-settings.js` |
| `EventFilterDialog.kt` | Per-calendar RSVP, repeat and title rule draft with Save, Preview matches and Back | `components/alarm-forms.js` (`eventFilterForm`) |
| `FormControls.kt` | Select fields, plain text inputs, outlined/text buttons and link rows drawn to the reference's form styles | `styles/components.css` (`.form-field`, `.title-rule`, `.button`, `.settings-row`) |
| `AlarmComponents.kt` | Next alarm, agenda rows, details, occurrence/series turn-off choice, management controls | `components/alarm-card.js`, `components/dialogs.js` |
| `PermissionComponents.kt` | Access status, explanations, permission rows/cards | `components/device-setup.js` |
| `Navigation.kt` | Bottom navigation and native icon geometry | `components/navigation.js` |
| `OnboardingScreen.kt` | Four-screen setup using shared controls | `screens/onboarding.js` |
| `HomeScreen.kt`, `CalendarsScreen.kt`, `SettingsScreen.kt` | Screen composition and local dialog state | `screens/` |
| `RingingScreen.kt` | Shared alarm surface with fixed actions | `screens/ringing.js` |
| `AppSurface.kt` | Centered responsive content, navigation, feedback and Undo | `app.js` |
| `ScreenPreviews.kt`, `CalendarAlarmApp.kt` | Invented fixtures in the production component tree | `fixtures.js`, reference scenarios |

`SetupFlow.kt` in application defines permission/selection guards and pure calendar preference edits. `StoredSettings` persists setup stage and appearance. `AlarmSettings.calendars` alone controls scheduling; remembered rules and times for calendars currently off do not select them.

To inspect reusable components in Android Studio, open **08 · Shared components** in `ScreenPreviews.kt`. Preview callbacks remain local or inert; the launcher always uses actual device state.

Safe-area ownership is explicit: `AppSurface` and onboarding Scaffolds inset and consume content
padding; navigation and onboarding footers own horizontal/bottom safe edges. Ringing owns all
safe edges, and `AppDialog` insets its native window before measuring scrollable content.
Defaults use dynamic `WindowInsets.safeDrawing`. `SafeAreaDeviceTest` injects asymmetric and
changing insets and a short viewport; it does not change phone navigation settings.

`DesignDeviceTest` writes only invented-fixture screenshots under app cache `design-checks`.
Device verification artifacts may be copied into `android/build/reports/device-design`. Device UI
tests temporarily keep their Activity window awake; this does not change global screen timeout.
