ఫోన్ డాక్టర్ v1.1 — ఆయుర్వాహిని తయారీ (ayurvahini.com)

కొత్త వెర్షన్ GitHub లో ఎలా పెట్టాలి (3 పనులు):

1) ఫైళ్లు అప్‌లోడ్:
   GitHub లో phone-doctor రిపో తెరవండి -> "Add file" -> "Upload files".
   ఈ జిప్ ఎక్స్‌ట్రాక్ట్ చేసి, లోపల ఉన్న "app" ఫోల్డర్, build.gradle, gradle.properties, settings.gradle, README.txt
   అన్నీ లాగి వదలండి (పాత వాటి స్థానంలో కొత్తవి వస్తాయి). "Commit changes" నొక్కండి.

2) workflow ఫైల్ మార్చడం (ముఖ్యం, ఇది వెబ్ అప్‌లోడ్‌లో రాదు):
   రిపోలో .github/workflows/main.yml ఫైల్ తెరవండి -> పెన్సిల్ (Edit) గుర్తు నొక్కండి ->
   లోపలి మొత్తం తీసేసి, WORKFLOW-main.yml.txt ఫైల్‌లోని మొత్తం కాపీ చేసి పేస్ట్ చేయండి -> "Commit changes".

3) రహస్య సంతకం (ఒక్కసారి మాత్రమే):
   రిపో -> Settings -> Secrets and variables -> Actions -> "New repository secret".
   Name: KS_B64
   Secret: KS_B64.txt ఫైల్‌లోని మొత్తం పొడవైన టెక్స్ట్ (ఇది రహస్యం, ఎవరికీ ఇవ్వకండి).
   -> "Add secret".

ఆ తర్వాత Actions లో బిల్డ్ అవుతుంది. ~3 నిమిషాల్లో Releases లో PhoneDoctor.apk వస్తుంది.
గమనిక: ఫోన్‌లో ఇప్పుడున్న పాత ఫోన్ డాక్టర్ యాప్‌ను ఒక్కసారి అన్‌ఇన్‌స్టాల్ చేసి, కొత్తది ఇన్‌స్టాల్ చేయండి
(సంతకం మారింది కాబట్టి). ఇకపై అన్ని అప్‌డేట్‌లు పైన నేరుగా ఇన్‌స్టాల్ అవుతాయి.

తనిఖీ (అప్‌లోడ్ అయ్యాక GitHub లో చూడండి):
 - app/src/main/java/com/swamy/phonedoctor ఫోల్డర్‌లో 9 ఫైళ్లు ఉండాలి (Branding.java, ShareProvider.java తో సహా).
 - app/src/main/assets లో photo.jpg ఉండాలి.
 - app/src/main/res/drawable-nodpi లో logo.webp, pd_icon.webp ఉండాలి.
 ఇవి కనిపించకపోతే కొత్త జిప్‌ను కొత్త ఫోల్డర్‌లో ఎక్స్‌ట్రాక్ట్ చేసి మళ్లీ అప్‌లోడ్ చేయండి.
