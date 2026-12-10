# Requirements: DD-44052 — Add defendant to a migrated Libra case via SPI

**Jira**: DD-44052 (parent DD-36221)

**As** a police force **I want** to use the SPI to add defendants to a case migrated from Libra **so that** I can do it the same way as for cases in Libra. Summons is out of scope.

**Today**: the SPI message reaches the migrated case, but PCF fails with an NPE and no defendant is added.

## Acceptance criteria
| AC | Given a migrated case with… | When SPI adds… | Then |
|---|---|---|---|
| AC1 | 1 defendant | 1 | the new defendant is added with their details |
| AC2 | 1 defendant | 2+ | all new defendants are added |
| AC3 | 2+ defendants | 1 | the new defendant is added |
| AC4 | 2+ defendants | 2+ | all new defendants are added |
| AC5 | any | any | added to the existing case; no second case on CP |
| AC6 | any | any | existing defendants are unchanged |
| AC7 | any | a resend, or an existing defendant | not added again |
| AC8 | any | any | police get the normal success response |
| AC9 | any | an invalid new defendant | it is held, not added; valid ones are still added; once corrected in the UI it is added to the existing case |
| AC10 | a case that wasn't migrated | any | behaviour unchanged |
| AC11 | any | — | the migrated case and its defendants are in the viewstore, so the error screen shows them; lookups by URN are unchanged |

AC1–AC4 come from Jira. AC11 comes from the TA. AC5–AC10 are derived and provisional until the BA answers.

**Out of scope**:
- summons;
- migrations from other sources;
- changing or removing defendants;
- SPI routing for a URN that also has an ejected case;
- CPS serve forms (PET, BCM, PTPH, COTR) for migrated cases;
- the Document Queue issue.

## Open questions (BA)
| # | Question |
|---|---|
| Q1 | AC2/AC3: the Jira title and the Given disagree on how many defendants the case starts with |
| Q2 | Which fields "all their details" covers |
| Q5 | Resend / existing defendants in the message: ignore? (today: ignored as duplicates) |
| Q6 | URN with both an ejected and a migrated case: which case gets the defendant? |
| Q7 | Add defendants to a migrated case that is inactive or finalised? |
| Q8 | A corrected defendant is re-validated against the migrated case's details, not the SPI message's. OK? |
| Q9 | Summons message on a migrated case: today parked for summons approval, then added to the existing case on approval. OK? Edge case: if that summons message has case errors and a user corrects the initiation code from `S` to non-summons, PCF would create a second case. Close it with an explicit Libra flag on the aggregate? (That would make `S` add directly, without summons approval.) |
| Q10 | Must work for cases migrated before the release (assumed yes) |
| Q11 | Confirm: a migrated case is never created again on CP |
| Q13 | Police get the same success response as for any other case? |
| Q14 | Case created via MCC then migrated: can SPI add to it? |
