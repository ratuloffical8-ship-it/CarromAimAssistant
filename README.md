<!--
File: README.md
Path: README.md
Status: আপডেট
-->

# Carrom Aim Assistant

Android অ্যাপ: স্ক্রিন ক্যাপচার করে Carrom Pool-এর বোর্ড, গুটি ও striker নিজে শনাক্ত করে এবং বোর্ডের ওপর floating overlay হিসেবে সেরা শটের লাইন, কোণ ও আনুমানিক পাওয়ার দেখায়।

## ফিচার

- সম্পূর্ণ অটোমেটিক শনাক্তকরণ (হাতে কিছু মেলাতে হয় না):
  - ৪টি কালো পকেট দেখে বোর্ডের অবস্থান ও মাপ
  - সাদা / কালো / লাল (Queen) গুটি, লেগে থাকা গুটিও আলাদা করে
  - নিচের লাইনে থাকা striker
  - HUD দেখে আপনি সাদা না কালো খেলছেন (Target: অটো)
- ৪টি পকেটের জন্য Direct shot (ghost-ball পদ্ধতি) ও এক দেয়ালে Bank shot
- পথে অন্য গুটি আছে কিনা যাচাই
- Aim angle (ওপর = 0°, ঘড়ির কাঁটার দিকে), Cut angle ও আনুমানিক Power %
- Floating bubble ও control panel (Aim, Angle, Bank, Queen, Target, Detection)
- স্ক্রিন ঘুরলে নিজে নতুন মাপে সাজে
- GitHub Actions দিয়ে APK বিল্ড

## বিল্ড

1. কোড GitHub repository-তে আপলোড করুন।
2. **Actions** ট্যাব থেকে **Build Android APK** চালান।
3. **Artifacts** থেকে APK ডাউনলোড করুন।

পুরোনো `CarromGuideView.kt` ফাইলটি মুছে ফেলতে হবে।

## ব্যবহার

1. **Start Assistant** চাপুন এবং Overlay, নোটিফিকেশন ও Screen capture অনুমতি দিন।
2. Carrom Pool-এর ম্যাচ খুলুন। আপনার পালায় striker নিচের লাইনে থাকলে সেরা শট দেখাবে:
   - নীল লাইন: striker-এর পথ, বৃত্ত: ghost ball (ধাক্কার মুহূর্তে striker-এর অবস্থান)
   - সবুজ লাইন: গুটির পকেটে যাওয়ার পথ
   - বেগুনি ড্যাশ: Bank shot
   - হলুদ লেখা: Aim, Cut angle ও Power %
3. **CA** বাবলে ট্যাপ করে panel খুলুন। কিছু ভুল ধরলে **Detection দেখাও** চালু করে দেখুন কী শনাক্ত হয়েছে।

## বাবল ও অ্যাপ আইকন

`app/src/main/res/drawable/` বা `mipmap-*` ফোল্ডারে ছবি রাখলে bubble-এ দেখাবে। নাম এগুলোর যেকোনো একটি হতে হবে (ছোট হাতের অক্ষর): `bubble_icon`, `floating_icon`, `ic_bubble`, `bubble`, `bubble_logo`, `ic_floating`, `app_logo`, `logo`।

## সীমাবদ্ধতা

- শনাক্তকরণ Carrom Pool-এর রঙ ও লেআউট মেপে তৈরি; অন্য গেমে কাজ করবে না।
- Foul/Multi Shot ব্যানার বা অ্যানিমেশনের সময় কিছু গুটি সাময়িক ভুল ধরা পড়তে পারে।
- Power % ও Bank shot আনুমানিক; স্পিন ও ঘর্ষণ হিসাবে নেই।
- অনলাইন মাল্টিপ্লেয়ার গেমে এ ধরনের সহায়ক টুল গেমের নিয়ম ভঙ্গ করতে পারে; নিজ দায়িত্বে ব্যবহার করুন।
