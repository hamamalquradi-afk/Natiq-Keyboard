#include <chrono>
#include <iostream>
#include <memory>
#include <sys/resource.h>
#include <ctime>
#include "slimt/Frontend.hh"
#include "slimt/Model.hh"
#include "slimt/Response.hh"
#include "slimt/Types.hh"
int main(int argc,char **argv) {
  if (argc!=4) return 2;
  using Clock=std::chrono::steady_clock;
  auto start=Clock::now();
  auto cpu=std::clock();
  std::string lang(argv[1]),base(argv[2]);
  slimt::Model::Config cfg;
  cfg.decoder_layers=std::stoi(argv[3]);
  slimt::Package<std::string> paths;
  paths.model=base+"/model."+lang+".intgemm.alphas.bin";
  paths.vocabulary=base+"/vocab."+lang+".spm";
  paths.shortlist=base+"/lex.50.50."+lang+".s2t.bin";
  auto model=std::make_shared<slimt::Model>(cfg,paths);
  slimt::Config config;
  config.cache_size=0;
  slimt::Blocking service(config);
  std::string line;
  while(std::getline(std::cin,line)) {
    auto result=service.translate(model,{line},slimt::Options{});
    auto us=std::chrono::duration_cast<std::chrono::microseconds>(Clock::now()-start).count();
    struct rusage rss{};
    getrusage(RUSAGE_SELF,&rss);
    std::cout<<us<<"\t"<<(std::clock()-cpu)*1000000.0/CLOCKS_PER_SEC<<"\t"<<rss.ru_maxrss<<"\t"<<result.at(0).target.text<<std::endl;
    start=Clock::now();cpu=std::clock();
  }
}
