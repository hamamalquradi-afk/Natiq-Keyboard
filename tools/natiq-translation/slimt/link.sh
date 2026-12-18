set -e
g++ -std=c++20 -O2 $(sed -n 's/^CXX_INCLUDES = //p' b/slimt/CMakeFiles/slimt-static.dir/flags.make) native.cpp -Wl,--start-group $(find b -name '*.a') -Wl,--end-group -pthread -o native
