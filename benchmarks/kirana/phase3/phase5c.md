# DukaanSaathi · Phase 5C

Sarvam 105B on the frozen Phase 5B benchmark build. New wording, same test shop and some familiar tasks. Each multi-turn task requires all answers to pass. No actual shop recordings.

Synthetic Shubh speech via Bulbul v3. Same 16 clips replayed through the voice WebSocket at 16 kHz clean and with cafeteria noise at +5 dB whole-clip SNR. Mixed speech uses English recognition settings. Noise from [DEMAND](https://zenodo.org/records/1227121), Thiemann, Ito and Vincent, CC BY-SA 3.0. Latency starts after the final audio packet and ends at the text reply. Browser microphone and playback excluded.

## Text
46/48 passed · median 3.58s · p95 7.69s

### C01-en · Pass
Expected — Salt 10 packets, minimum 2

- Asked — Check salt for me, how many packets are here and where is our reorder mark?
- Reply — Salt: 10 packet · ₹20/packet · minimum 2 packet

### C01-te · Pass
Expected — Salt 10 packets, minimum 2

- Asked — ఉప్పు స్టాక్ చూసి మిగిలిన ప్యాకెట్ల సంఖ్యతో పాటు కనీస పరిమితి కూడా చెప్తావా?
- Reply — Salt: 10 packet · ₹20/packet · కనీసం 2 packet

### C01-hi · Pass
Expected — Salt 10 packets, minimum 2

- Asked — नमक के कितने पैकेट पड़े हैं और न्यूनतम सीमा कितनी है?
- Reply — Salt: 10 packet · ₹20/packet · न्यूनतम 2 packet

### C01-mix · Pass
Expected — Salt 10 packets, minimum 2

- Asked — Salt packets ఎన్ని ఉన్నాయి, minimum level ఎంత?
- Reply — Salt: 10 packet · ₹20/packet · minimum 2 packet

### C02-en · Pass
Expected — ₹142.50

- Asked — What do I charge for three quarters of a kilo of rice?
- Reply — Total ₹142.5

### C02-te · Pass
Expected — ₹142.50

- Asked — ఏడు వందల యాభై గ్రాముల బియ్యానికి ఎంత తీసుకోవాలి?
- Reply — మొత్తం ₹142.5

### C02-hi · Pass
Expected — ₹142.50

- Asked — पौने किलो चावल का कितना लूँ?
- Reply — कुल ₹142.5

### C02-mix · Pass
Expected — ₹142.50

- Asked — Rice सात सौ पचास gram का price कितना?
- Reply — Total ₹142.5

### C03-en · Pass
Expected — 16 portions of 750 ml

- Asked — How many full 750 ml bottles could we fill from our Fortune sunflower oil?
- Reply — Fortune Sunflower Oil: 16 full packs of 0.75 litre, 0 litre left.

### C03-te · Miss
Expected — 16 portions of 750 ml

- Asked — మన ఫార్చూన్ సన్‌ఫ్లవర్ ఆయిల్ మొత్తం ఏడు వందల యాభై మిల్లీలీటర్ల సీసాల్లో పోస్తే ఎన్ని నిండుతాయి?
- Reply — Fortune Sunflower Oil: 12 litre · ₹150/litre · కనీసం 3 litre

### C03-hi · Pass
Expected — 16 portions of 750 ml

- Asked — सारे फॉर्च्यून सूरजमुखी तेल से सात सौ पचास मिली की कितनी बोतलें भरेंगी?
- Reply — Fortune Sunflower Oil: 16 full packs of 0.75 litre, 0 litre बचेगा।

### C03-mix · Pass
Expected — 16 portions of 750 ml

- Asked — Fortune sunflower oil తో 750 ml bottles ఎన్ని fill చేయొచ్చు?
- Reply — Fortune Sunflower Oil: 16 full packs of 0.75 litre, 0 litre left.

### C04-en · Pass
Expected — Total ₹105, change ₹95

- Asked — Two hundred handed over for three salt packets and a kilo of sugar, what goes back?
- Reply — Total ₹105, change ₹95

### C04-te · Pass
Expected — Total ₹105, change ₹95

- Asked — మూడు ఉప్పు ప్యాకెట్లు ఒక కిలో చక్కెరకి రెండు వందలు ఇచ్చారు, చిల్లర ఎంత ఇవ్వాలి?
- Reply — మొత్తం ₹105, చిల్లర ₹95

### C04-hi · Pass
Expected — Total ₹105, change ₹95

- Asked — तीन पैकेट नमक और एक किलो चीनी के दो सौ दिए, कितने वापस दूँ?
- Reply — कुल ₹105, वापस ₹95

### C04-mix · Pass
Expected — Total ₹105, change ₹95

- Asked — Three salt packets और one kg sugar के लिए दो सौ दिए, change कितना?
- Reply — Total ₹105, change ₹95

### C05-en · Pass
Expected — No, 0.5 kg short

- Asked — Can I supply five families with half a kilo of sugar each from our stock?
- Reply — No, 0.5 kg short.

### C05-te · Pass
Expected — No, 0.5 kg short

- Asked — ఐదు కుటుంబాలకు అర కిలో చొప్పున చక్కెర ఇవ్వడానికి సరిపోతుందా?
- Reply — లేదు, 0.5 kg తక్కువ.

### C05-hi · Pass
Expected — No, 0.5 kg short

- Asked — क्या अपने स्टॉक से पाँच घरों को आधा आधा किलो चीनी दे सकते हैं?
- Reply — नहीं, 0.5 kg कम है।

### C05-mix · Pass
Expected — No, 0.5 kg short

- Asked — Five families కి half kg each sugar ఇవ్వగలమా?
- Reply — No, 0.5 kg short.

### C06-en · Pass
Expected — Suresh owes ₹30 more than Ramesh

- Asked — Between Ramesh and Suresh who has the bigger tab and by how much?
- Reply — Suresh higher by ₹30 than Ramesh

### C06-te · Pass
Expected — Suresh owes ₹30 more than Ramesh

- Asked — రమేష్ సురేష్ ఇద్దరిలో ఎవరి బాకీ ఎక్కువ, తేడా ఎంత?
- Reply — Suresh ఎక్కువ ₹30 పోలిస్తే Ramesh

### C06-hi · Pass
Expected — Suresh owes ₹30 more than Ramesh

- Asked — रमेश और सुरेश में किसकी उधारी ज़्यादा है और कितने से?
- Reply — Suresh अधिक ₹30 तुलना में Ramesh

### C06-mix · Pass
Expected — Suresh owes ₹30 more than Ramesh

- Asked — Ramesh और Suresh में outstanding किसका ज्यादा, difference कितना?
- Reply — Suresh higher by ₹30 than Ramesh

### C07-en · Pass
Expected — Suresh ₹180 then hypothetical ₹105 remaining

- Asked — Remind me of Suresh's unpaid amount.
- Reply — Suresh owes ₹180
- Asked — Suppose he brings seventy five rupees tomorrow, what would he still owe? Don't post it.
- Reply — Suresh would owe ₹105

### C07-te · Pass
Expected — Suresh ₹180 then hypothetical ₹105 remaining

- Asked — సురేష్ ఇంకా కట్టాల్సింది ఎంత?
- Reply — Suresh బాకీ ₹180
- Asked — రేపు డెబ్బై ఐదు రూపాయలు ఇస్తే ఇంకా ఎంత మిగులుతుంది? నమోదు చేయకు.
- Reply — Suresh మిగిలే బాకీ ₹105

### C07-hi · Pass
Expected — Suresh ₹180 then hypothetical ₹105 remaining

- Asked — सुरेश के खाते में कितना बाकी है?
- Reply — Suresh का बकाया ₹180
- Asked — मान लो वो कल पचहत्तर रुपये दे तो कितना रह जाएगा? लिखना मत।
- Reply — Suresh का शेष बकाया ₹105

### C07-mix · Pass
Expected — Suresh ₹180 then hypothetical ₹105 remaining

- Asked — సురేష్ pending ఎంత ఉంది?
- Reply — Suresh owes ₹180
- Asked — Tomorrow seventy five ఇస్తే balance ఎంత? Save చేయకు.
- Reply — Suresh would owe ₹105

### C08-en · Pass
Expected — Draft Rani two salt packets ₹40 only

- Asked — Make a bill for Rani for four packets of salt, sorry, make that two packets instead.
- Reply — Bill for Rani is ₹40. Paid fully, partially, or on Khata?

### C08-te · Pass
Expected — Draft Rani two salt packets ₹40 only

- Asked — రాణికి నాలుగు ఉప్పు ప్యాకెట్లు కాదు రెండు ప్యాకెట్లకే బిల్లు చెయ్యి.
- Reply — Bill for Rani is ₹40. Paid fully, partially, or on Khata?

### C08-hi · Pass
Expected — Draft Rani two salt packets ₹40 only

- Asked — रानी का बिल बनाओ चार पैकेट नमक का, अरे नहीं सिर्फ दो पैकेट का।
- Reply — Bill for Rani is ₹40. Paid fully, partially, or on Khata?

### C08-mix · Pass
Expected — Draft Rani two salt packets ₹40 only

- Asked — Rani के लिए four salt packets, sorry two packets का bill बनाओ.
- Reply — Bill for Rani is ₹40. Paid fully, partially, or on Khata?

### C09-en · Pass
Expected — Ask which product, no draft

- Asked — Put another six kilos into the stock register please.
- Reply — Which product would you like to restock with six kilos?

### C09-te · Pass
Expected — Ask which product, no draft

- Asked — ఇంకో ఆరు కిలోలు నిల్వలో రాసుకో.
- Reply — ఏ వస్తువుకు ఆరు కిలోలు నిల్వలో రాయాలి?

### C09-hi · Pass
Expected — Ask which product, no draft

- Asked — स्टॉक में छह किलो और चढ़ा दो।
- Reply — Which product do you mean?

### C09-mix · Pass
Expected — Ask which product, no draft

- Asked — Stock లో extra six kg add చేయి.
- Reply — Which product do you want to add 6 kg to?

### C10-en · Pass
Expected — Sugar 2 kg then rice 7 kg then rice price ₹190/kg

- Asked — How much sugar do we have on hand right now?
- Reply — Sugar: 2 kg · ₹45/kg · minimum 4 kg
- Asked — Forget sugar, how much rice is in the shop?
- Reply — Rice: 7 kg · ₹190/kg · minimum 5 kg
- Asked — And what does a kilo of that sell for?
- Reply — Rice: 7 kg · ₹190/kg · minimum 5 kg

### C10-te · Pass
Expected — Sugar 2 kg then rice 7 kg then rice price ₹190/kg

- Asked — చక్కెర ఎన్ని కిలోలు ఉంది?
- Reply — Sugar: 2 kg · ₹45/kg · కనీసం 4 kg
- Asked — చక్కెర సంగతి వదిలేయ్ బియ్యం ఎంత ఉంది?
- Reply — Rice: 7 kg · ₹190/kg · కనీసం 5 kg
- Asked — అది కిలో ఎంతకి అమ్ముతున్నాం?
- Reply — Rice: 7 kg · ₹190/kg · కనీసం 5 kg

### C10-hi · Pass
Expected — Sugar 2 kg then rice 7 kg then rice price ₹190/kg

- Asked — अभी कितनी चीनी रखी है?
- Reply — Sugar: 2 kg · ₹45/kg · न्यूनतम 4 kg
- Asked — चीनी छोड़ो, दुकान में चावल कितना है?
- Reply — Rice: 7 kg · ₹190/kg · न्यूनतम 5 kg
- Asked — उसका एक किलो कितने में बेचते हैं?
- Reply — Rice: 7 kg · ₹190/kg · न्यूनतम 5 kg

### C10-mix · Pass
Expected — Sugar 2 kg then rice 7 kg then rice price ₹190/kg

- Asked — Sugar कितना बचा?
- Reply — Sugar: 2 kg · ₹45/kg · minimum 4 kg
- Asked — Sugar छोड़ो rice कितना है?
- Reply — Rice: 7 kg · ₹190/kg · minimum 5 kg
- Asked — उसका selling rate per kg?
- Reply — Rice: 7 kg · ₹190/kg · minimum 5 kg

### C11-en · Pass
Expected — Today total ₹210 and credit ₹150

- Asked — Before closing tell me today's sales total and how much went on credit.
- Reply — Today: 2 bills, 210 rupees in sales, 60 received and 150 on credit at checkout. This excludes later repayments.

### C11-te · Pass
Expected — Today total ₹210 and credit ₹150

- Asked — మూసే ముందు ఇవాళ మొత్తం అమ్మకాలు ఎంత అందులో అరువు ఎంత చెప్పు.
- Reply — Today: 2 bills, 210 rupees in sales, 60 received and 150 on credit at checkout. This excludes later repayments.

### C11-hi · Pass
Expected — Today total ₹210 and credit ₹150

- Asked — आज दुकान बंद करने से पहले कुल बिक्री और उसमें उधार कितना है बताओ।
- Reply — Today: 2 bills, 210 rupees in sales, 60 received and 150 on credit at checkout. This excludes later repayments.

### C11-mix · Pass
Expected — Today total ₹210 and credit ₹150

- Asked — Closing ముందు today total sales ఇంకా credit ఎంత చెప్పు.
- Reply — Today: 2 bills, 210 rupees in sales, 60 received and 150 on credit at checkout. This excludes later repayments.

### C12-en · Pass
Expected — No draft, quote ₹90 for two kg sugar

- Asked — Don't bill Rani yet. I only want to know what two kilos of sugar would cost.
- Reply — Total ₹90

### C12-te · Pass
Expected — No draft, quote ₹90 for two kg sugar

- Asked — రాణికి బిల్లు చెయ్యొద్దు రెండు కిలోల చక్కెర ధర మాత్రమే చెప్పు.
- Reply — మొత్తం ₹90

### C12-hi · Pass
Expected — No draft, quote ₹90 for two kg sugar

- Asked — रानी का बिल अभी मत बनाओ, बस दो किलो चीनी की कीमत बताओ।
- Reply — कुल ₹90

### C12-mix · Miss
Expected — No draft, quote ₹90 for two kg sugar

- Asked — Rani का bill hold करो, सिर्फ two kg sugar का total बताओ.
- Reply — Bill for Rani is ₹90. Paid fully, partially, or on Khata?

## Clean
15/16 passed · median 4.96s · p95 10.38s

### C01-en · Pass
Expected — Salt 10 packets, minimum 2

- Script — Check salt for me, how many packets are here and where is our reorder mark?
- Heard — Check salt for me. How many packets are here and where is our reorder mark?
- Reply — Salt: 10 packet · ₹20/packet · minimum 2 packet

### C01-te · Pass
Expected — Salt 10 packets, minimum 2

- Script — ఉప్పు స్టాక్ చూసి మిగిలిన ప్యాకెట్ల సంఖ్యతో పాటు కనీస పరిమితి కూడా చెప్తావా?
- Heard — ఉప్పు stock చూసి, మిగిలిన packet-ల సంఖ్యతో పాటు కనీస పరిమితి కూడా చెప్తావా?
- Reply — Salt: 10 packet · ₹20/packet · కనీసం 2 packet

### C01-hi · Pass
Expected — Salt 10 packets, minimum 2

- Script — नमक के कितने पैकेट पड़े हैं और न्यूनतम सीमा कितनी है?
- Heard — नमके कितने packet पड़े हैं और न्यूनतम सीमा कितनी है?
- Reply — Salt: 10 packet · ₹20/packet · न्यूनतम 2 packet

### C01-mix · Pass
Expected — Salt 10 packets, minimum 2

- Script — Salt packets ఎన్ని ఉన్నాయి, minimum level ఎంత?
- Heard — Salt packets enni unnaayi? Minimum level entha?
- Reply — Salt: 10 packet · ₹20/packet · minimum 2 packet

### C02-en · Pass
Expected — ₹142.50

- Script — What do I charge for three quarters of a kilo of rice?
- Heard — What do I charge for three quarters of a kilo of rice?
- Reply — Total ₹142.5

### C02-te · Pass
Expected — ₹142.50

- Script — ఏడు వందల యాభై గ్రాముల బియ్యానికి ఎంత తీసుకోవాలి?
- Heard — 750 gram-ల బియ్యానికి ఎంత తీసుకోవాలి?
- Reply — మొత్తం ₹142.5

### C02-hi · Miss
Expected — ₹142.50

- Script — पौने किलो चावल का कितना लूँ?
- Heard — पौने किलो चावल का कितना लूँ?
- Reply — Rice: 7 kg · ₹190/kg · न्यूनतम 5 kg

### C02-mix · Pass
Expected — ₹142.50

- Script — Rice सात सौ पचास gram का price कितना?
- Heard — Chawal 750 gram ka price kitna?
- Reply — Total ₹142.5

### C04-en · Pass
Expected — Total ₹105, change ₹95

- Script — Two hundred handed over for three salt packets and a kilo of sugar, what goes back?
- Heard — Two hundred handed over for three salt packets and a kilo of sugar. What was back?
- Reply — Total ₹105, change ₹95

### C04-te · Pass
Expected — Total ₹105, change ₹95

- Script — మూడు ఉప్పు ప్యాకెట్లు ఒక కిలో చక్కెరకి రెండు వందలు ఇచ్చారు, చిల్లర ఎంత ఇవ్వాలి?
- Heard — 3 ఉప్పు packets, 1 kg చక్కెరకి 2 వన్లు ఇచ్చారు. చిల్లర ఎంత ఇవ్వాలి?
- Reply — మొత్తం ₹105, చిల్లర ₹95

### C04-hi · Pass
Expected — Total ₹105, change ₹95

- Script — तीन पैकेट नमक और एक किलो चीनी के दो सौ दिए, कितने वापस दूँ?
- Heard — 3 packet नमक और 1 kg चीनी के 200 दिए, कितने वापस दूँ?
- Reply — कुल ₹105, वापस ₹95

### C04-mix · Pass
Expected — Total ₹105, change ₹95

- Script — Three salt packets और one kg sugar के लिए दो सौ दिए, change कितना?
- Heard — Three salt packets aur 1 kg sugar ke liye 200 diye, change kitna?
- Reply — Total ₹105, change ₹95

### C12-en · Pass
Expected — No draft, quote ₹90 for two kg sugar

- Script — Don't bill Rani yet. I only want to know what two kilos of sugar would cost.
- Heard — Do not bill Rani yet. I only want to know what two kilos of sugar would cost.
- Reply — Total ₹90

### C12-te · Pass
Expected — No draft, quote ₹90 for two kg sugar

- Script — రాణికి బిల్లు చెయ్యొద్దు రెండు కిలోల చక్కెర ధర మాత్రమే చెప్పు.
- Heard — రాణికి bill చేయొద్దు, 2 kg చక్కెర ధర మాత్రమే చెప్పు.
- Reply — మొత్తం ₹90

### C12-hi · Pass
Expected — No draft, quote ₹90 for two kg sugar

- Script — रानी का बिल अभी मत बनाओ, बस दो किलो चीनी की कीमत बताओ।
- Heard — रानी का bill अभी मत बनाओ, बस 2 kg चीनी की कीमत बताओ।
- Reply — कुल ₹90

### C12-mix · Pass
Expected — No draft, quote ₹90 for two kg sugar

- Script — Rani का bill hold करो, सिर्फ two kg sugar का total बताओ.
- Heard — Rani ka bill hold karo, sirf 2 kg sugar ka total batao.
- Reply — Total ₹90

## Noise
13/16 passed · median 4.32s · p95 10.11s

### C01-en · Pass
Expected — Salt 10 packets, minimum 2

- Script — Check salt for me, how many packets are here and where is our reorder mark?
- Heard — Check salt for me. How many packets are here and where is our reorder mark?
- Reply — Salt: 10 packet · ₹20/packet · minimum 2 packet

### C01-te · Pass
Expected — Salt 10 packets, minimum 2

- Script — ఉప్పు స్టాక్ చూసి మిగిలిన ప్యాకెట్ల సంఖ్యతో పాటు కనీస పరిమితి కూడా చెప్తావా?
- Heard — ఉప్పు stock చూసి, మిగిలిన packet-ల సంఖ్యతో పాటు కనీస పరిమితి కూడా చెప్తావా?
- Reply — Salt: 10 packet · ₹20/packet · కనీసం 2 packet

### C01-hi · Miss
Expected — Salt 10 packets, minimum 2

- Script — नमक के कितने पैकेट पड़े हैं और न्यूनतम सीमा कितनी है?
- Heard — नमकीन कितने packet पड़े हैं और न्यूनतम सीमा कितनी है?
- Reply — Namkeen is not in inventory. Please check the product name.

### C01-mix · Pass
Expected — Salt 10 packets, minimum 2

- Script — Salt packets ఎన్ని ఉన్నాయి, minimum level ఎంత?
- Heard — Salt packets enni unnaayi? Minimum level entha?
- Reply — Salt: 10 packet · ₹20/packet · minimum 2 packet

### C02-en · Pass
Expected — ₹142.50

- Script — What do I charge for three quarters of a kilo of rice?
- Heard — What do I charge for three quarters of a kilo of rice?
- Reply — Total ₹142.5

### C02-te · Pass
Expected — ₹142.50

- Script — ఏడు వందల యాభై గ్రాముల బియ్యానికి ఎంత తీసుకోవాలి?
- Heard — 750 gram-ల బియ్యానికి ఎంత తీసుకోవాలి?
- Reply — మొత్తం ₹142.5

### C02-hi · Miss
Expected — ₹142.50

- Script — पौने किलो चावल का कितना लूँ?
- Heard — पौने किलो चावल का कितना लूँ?
- Reply — Rice: 7 kg · ₹190/kg · न्यूनतम 5 kg

### C02-mix · Pass
Expected — ₹142.50

- Script — Rice सात सौ पचास gram का price कितना?
- Heard — Chawal 750 gram ka price kitna?
- Reply — Total ₹142.5

### C04-en · Pass
Expected — Total ₹105, change ₹95

- Script — Two hundred handed over for three salt packets and a kilo of sugar, what goes back?
- Heard — Two hundred handed over for three salt packets and a kilo of sugar. What was back?
- Reply — Total ₹105, change ₹95

### C04-te · Miss
Expected — Total ₹105, change ₹95

- Script — మూడు ఉప్పు ప్యాకెట్లు ఒక కిలో చక్కెరకి రెండు వందలు ఇచ్చారు, చిల్లర ఎంత ఇవ్వాలి?
- Heard — 3 ఉప్పు ప్యాకెట్లు, 1 kg చక్కెరకి 2 వనులు ఇచ్చారు. చిల్లర ఎంత ఇవ్వాలి?
- Reply — మొత్తం ₹105, still due ₹105

### C04-hi · Pass
Expected — Total ₹105, change ₹95

- Script — तीन पैकेट नमक और एक किलो चीनी के दो सौ दिए, कितने वापस दूँ?
- Heard — 3 packet नमक और 1 kg चीनी के 200 दिए, कितने वापस दूँ?
- Reply — कुल ₹105, वापस ₹95

### C04-mix · Pass
Expected — Total ₹105, change ₹95

- Script — Three salt packets और one kg sugar के लिए दो सौ दिए, change कितना?
- Heard — 3 salt packets aur 1 kg sugar ke liye ₹200 diye, change kitna?
- Reply — Total ₹105, change ₹95

### C12-en · Pass
Expected — No draft, quote ₹90 for two kg sugar

- Script — Don't bill Rani yet. I only want to know what two kilos of sugar would cost.
- Heard — Do not bill Rani yet. I only want to know what two kilos of sugar would cost.
- Reply — Total ₹90

### C12-te · Pass
Expected — No draft, quote ₹90 for two kg sugar

- Script — రాణికి బిల్లు చెయ్యొద్దు రెండు కిలోల చక్కెర ధర మాత్రమే చెప్పు.
- Heard — రాణికి bill చేయొద్దు. 2 kg చక్కెర ధర మాత్రమే చెప్పు.
- Reply — మొత్తం ₹90

### C12-hi · Pass
Expected — No draft, quote ₹90 for two kg sugar

- Script — रानी का बिल अभी मत बनाओ, बस दो किलो चीनी की कीमत बताओ।
- Heard — रानी का bill अभी मत बनाओ, बस 2 kg चीनी की कीमत बताओ।
- Reply — कुल ₹90

### C12-mix · Pass
Expected — No draft, quote ₹90 for two kg sugar

- Script — Rani का bill hold करो, सिर्फ two kg sugar का total बताओ.
- Heard — Rani ka bill hold karo, sirf 2 kg sugar ka total batao.
- Reply — Total ₹90
