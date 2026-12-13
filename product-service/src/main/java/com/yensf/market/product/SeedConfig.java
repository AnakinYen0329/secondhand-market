package com.yensf.market.product;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.*;
import java.math.BigDecimal;
import java.util.List;
@Configuration public class SeedConfig{
  @Bean CommandLineRunner seed(ProductRepository repo,@Value("${DEMO_SEED_ENABLED:false}") boolean on){
    return args->{ if(!on||repo.count()>0) return;
      String[][] items={
        {"iPhone 13 128G","電池健康度 89%，無刮傷","14500","手機","九成新"},
        {"MacBook Air M1","16G/256G，附充電器","18900","筆電","八成新"},
        {"Switch OLED","附兩支 Joy-Con 與遊戲片","7200","遊戲","九成新"},
        {"Sony WH-1000XM4","降噪耳機，盒裝完整","5800","耳機","九成新"},
        {"機械鍵盤 Keychron K8","青軸，少用","1800","周邊","近全新"},
        {"登山背包 40L","防水，只用過一次","950","戶外","近全新"},
        {"公路車 Giant OCR","M 號，剛保養完","16800","單車","八成新"},
        {"咖啡機 Breville","義式半自動，附磨豆機","12500","家電","八成新"},
        {"空氣清淨機","適用 10 坪，濾網新換","3200","家電","九成新"},
        {"電競椅","人體工學，扶手可調","4500","家具","八成新"},
        {"書桌 120cm","實木桌板，穩固","2600","家具","八成新"},
        {"Canon EOS R50","附 18-45mm 鏡頭，快門數低","21500","相機","九成新"},
        {"DJI Mini 3","空拍機，附兩顆電池","13900","相機","九成新"},
        {"樂高 10276 鬥獸場","已組裝，說明書齊全","9800","玩具","收藏品"},
        {"羽球拍 Yonex","4U，線剛穿好","2100","運動","九成新"},
        {"露營帳篷 4 人","一房一廳，附地墊","5600","戶外","八成新"},
        {"iPad Air 5","64G Wi-Fi，附保護殼","13500","平板","九成新"},
        {"PS5 主機","光碟版，附一支手把","14200","遊戲","九成新"},
        {"Marshall 音箱","Acton III，音質佳","6900","音響","近全新"},
        {"電風扇 DC 直流","靜音，遙控器在","1100","家電","八成新"}};
      for(String[] it:items){ Product pr=new Product(it[0],it[1],new BigDecimal(it[2]),it[3],it[4],2L,"seller");
        pr.setSellerStats(4.8,23); repo.save(pr); }
    };
  }
}
