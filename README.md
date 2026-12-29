# LeifBot

Ein Minecraft-Bot für faire Schwert-Duelle. Fabric-Mod für Minecraft **26.2**, läuft auf Servern und in der Einzelspielerwelt (mit Cheats).

## Installieren
`leifbot-1.1.jar` und [Fabric API](https://modrinth.com/mod/fabric-api) in den Ordner `mods` legen. Benötigt Java 25 und Fabric Loader ab 0.20.

## Befehle
| Befehl | Wirkung |
|---|---|
| `/leifbot spawn [Name] [x y z]` | Bot mit Diamantausrüstung erscheint |
| `/leifbot fight <Bot> <Ziel>` | Kampf beginnt |
| `/leifbot leicht\|mittel\|stark <Bot>` | Spielstufe, Standard ist stark |
| `/leifbot kit <Spieler>` | gleiche Ausrüstung für dich (**leert dein Inventar**) |
| `/leifbot stop <Bot>` | Bot steht still |
| `/leifbot remove` | alle Bots entfernen |

## So denkt er
In jedem Tick spielt er Hunderte kurzer Zugfolgen mit nachgebauter Minecraft-Physik durch (`DuelSim`, `Planner`) und nimmt die beste. Der Gegner wird dabei durch das Bewegungsmuster vorhergesagt, das zuletzt am besten passte. `Brain` ist für Sehen, Zielen und Schlagen zuständig.

Er hält sich an Spielerregeln: höchstens 3 Blöcke Reichweite mit Fadenkreuz auf dem Gegner, normaler Cooldown, begrenzte Drehung, voller Rückstoß.

## Testergebnisse von 1.1
Nur Schwert, gleiche Diamantausrüstung, keine Heilung, flacher Boden, kein Ping, höchste Stufe des Gegners.

| Gegner | Siege |
|---|---|
| VexBot 3.4.12 | 500 / 500 |
| PvPBotR 4.0.1 | 100 / 100 |
| Carpet PvP 26.2-19 | 100 / 100 |
| SMP PvP Bots 1.2 | 100 / 100 |
| PVP Bot 0.0.16 (Minecraft 1.21.11) | 100 / 100 |
| Super PvPBot 4.0.1 (Minecraft 1.21.11) | 12 / 12 |
| WraithArmy 1.0.1, Boss-Stufe | **0 / 8** |

WraithArmy ist kein reiner Schwertkampf: Der Boss trägt verzauberte Ausrüstung, heilt sich und hat mehrere Totems. LeifBot bekam dort dieselbe Ausrüstung mit einem Totem.
Super PvPBot startete oft gar nicht; diese Runden wurden verworfen.
Auf Stufe „mittel“ gewann die Vorversion 13 von 60 Kämpfen gegen VexBot, auf „leicht“ 0 von 60.

**Nicht getestet:** Kämpfe gegen Menschen, echter Ping, unebenes Gelände, Verzauberungen, andere Waffen.

## Versionen
- **1.1:** setzt nach, wenn der Gegner Abstand hält; feiner abgestimmte Planung
- **1.0:** erste Fassung mit Vorausberechnung

## Entwickeln
`./gradlew build` baut die Mod. `dev/arena.py <Gegner> [Kämpfe] [Arenen]` startet Testkämpfe; Gegner stehen in `dev/opponents.json` und werden nicht mitgeliefert. Die Tests auf 1.21.11 liefen mit einem eigenen Testbau, der hier nicht enthalten ist.
