/*
  Eye switch: ESP32 relay box.

  Reads one command per line from the Android app over USB serial and pulses a relay
  wired to a 3.5 mm mono jack. To the toy it's the same as a normal adapted switch press.

  Protocol:
      A<ms>\n   pulse relay A (jack A), e.g. A250
      B<ms>\n   pulse relay B (jack B)
      T<ms>\n   same as A, for the first app version
      PING\n    replies PONG
  Anything else is ignored. Pulse length is clamped to MIN/MAX_PULSE_MS.

  Wiring:
    ESP32 5V -> VCC, GND -> GND, D5 -> IN1 (A), D18 -> IN2 (B, optional)
    each relay's COM / NO -> the two wires of its jack (NO is open until pressed)

  Most cheap relay modules switch on when IN is LOW. Set RELAY_ACTIVE_HIGH to match.
  If a relay clicks on at power-up and off when triggered, it's the wrong way round.
*/

const int  RELAY_A_PIN       = 5;
const int  RELAY_B_PIN       = 18;
const bool RELAY_ACTIVE_HIGH = true;   // set false if your module is active low

const int  DEFAULT_PULSE_MS  = 250;
const int  MIN_PULSE_MS      = 50;
const int  MAX_PULSE_MS      = 2000;

const unsigned long SERIAL_BAUD = 115200;

// LED shows each press, handy when testing without the phone.
const int LED_PIN = 2;

void setRelay(int pin, bool closed) {
  bool level = RELAY_ACTIVE_HIGH ? closed : !closed;
  digitalWrite(pin, level ? HIGH : LOW);
  digitalWrite(LED_PIN, closed ? HIGH : LOW);
}

void pulseRelay(int pin, char name, int ms) {
  if (ms <= 0) ms = DEFAULT_PULSE_MS;
  if (ms < MIN_PULSE_MS) ms = MIN_PULSE_MS;
  if (ms > MAX_PULSE_MS) ms = MAX_PULSE_MS;

  setRelay(pin, true);
  delay(ms);
  setRelay(pin, false);

  Serial.print("OK ");
  Serial.print(name);
  Serial.println(ms);
}

void setup() {
  pinMode(RELAY_A_PIN, OUTPUT);
  pinMode(RELAY_B_PIN, OUTPUT);
  pinMode(LED_PIN, OUTPUT);
  setRelay(RELAY_A_PIN, false);    // start with both switches open
  setRelay(RELAY_B_PIN, false);

  Serial.begin(SERIAL_BAUD);
  delay(200);
  Serial.println("EyeSwitch relay ready");
}

void loop() {
  if (!Serial.available()) return;

  String line = Serial.readStringUntil('\n');
  line.trim();
  if (line.length() == 0) return;

  if (line == "PING") {
    // Lets the app or the Arduino serial monitor confirm the board is alive.
    Serial.println("PONG");
    return;
  }

  char c = line.charAt(0);
  int ms = line.substring(1).toInt();
  if (c == 'A' || c == 'T') {
    pulseRelay(RELAY_A_PIN, 'A', ms);
  } else if (c == 'B') {
    pulseRelay(RELAY_B_PIN, 'B', ms);
  }
}
