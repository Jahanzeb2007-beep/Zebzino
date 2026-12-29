#include <random>
// bets: 0..36 single number, 37..39 dozens, 40 red, 41 black, 42 odd, 43 even
extern "C" int zz_payout(int bet, int n) {          // total returned per 1 staked
  static const bool RED[37] = {0,1,0,1,0,1,0,1,0,1,0,0,1,0,1,0,1,0,1,1,0,1,0,1,0,1,0,1,0,0,1,0,1,0,1,0,1};
  if (bet <= 36) return bet == n ? 36 : 0;
  if (n == 0) return 0;
  if (bet <= 39) return (n - 1) / 12 == bet - 37 ? 3 : 0;
  bool win = bet == 40 ? RED[n] : bet == 41 ? !RED[n] : bet == 42 ? n % 2 == 1 : n % 2 == 0;
  return win ? 2 : 0;
}
extern "C" int zz_spin() {
  static std::random_device rd;
  return std::uniform_int_distribution<int>(0, 36)(rd);
}
