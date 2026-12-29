using System;
using System.Runtime.InteropServices;
// Fails the build if any bet does not return exactly 36/37 (97.30%).
[DllImport("zebzino_core")] static extern int zz_payout(int bet, int n);
for (int bet = 0; bet < 44; bet++) {
    int total = 0;
    for (int n = 0; n < 37; n++) total += zz_payout(bet, n);
    if (total != 36) { Console.Error.WriteLine($"Bet {bet} wrong: {total}/37"); Environment.Exit(1); }
}
Console.WriteLine("Zebzino rules verified: 44 bets, return 97.30%");
