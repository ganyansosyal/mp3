#include <algorithm>
#include <chrono>
#include <iostream>
#include <random>
#include <string>
#include <vector>

struct Sarki { std::string ad; int sure; };

int main() {
    const int N = 1000000;
    std::mt19937 rng(42);
    std::vector<Sarki> l; l.reserve(N);
    for (int i = 0; i < N; i++)
        l.push_back({"Sarki " + std::to_string(rng() % 1000000), (int)(rng() % 300)});

    auto t0 = std::chrono::steady_clock::now();
    std::sort(l.begin(), l.end(), [](const Sarki& a, const Sarki& b) { return a.ad < b.ad; });
    long bulunan = 0;
    for (const auto& s : l) if (s.ad.find("999") != std::string::npos) bulunan++;
    auto t1 = std::chrono::steady_clock::now();

    std::cout << "C++    : " << std::chrono::duration_cast<std::chrono::milliseconds>(t1 - t0).count()
              << " ms (bulunan: " << bulunan << ")\n";
}
