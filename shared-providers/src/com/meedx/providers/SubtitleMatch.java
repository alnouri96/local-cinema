package com.meedx.providers;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Evidence-based ordering. Unknown release evidence cannot produce Excellent/High. */
public final class SubtitleMatch {
    private SubtitleMatch(){}
    private static final Pattern EPISODE = Pattern.compile("(?i)(?:^|[^a-z0-9])(?:s(\\d{1,2})[ ._-]*e|([0-9]{1,2})x)(\\d{1,3})(?!\\d)");
    private static final Pattern SEASON = Pattern.compile("(?i)(?:^|[^a-z0-9])s(?:eason[ ._-]*)?(\\d{1,2})(?![a-z0-9])");
    private static final Pattern SHORT_EPISODE = Pattern.compile("(?i)(?:^|[^a-z0-9])(?:e(?:p(?:isode)?)?|part)[ ._-]*(\\d{1,3})(?![a-z0-9])");
    private static final Pattern NUMBERED_FILE = Pattern.compile("(?i)^(\\d{1,3})(?:[ ._-][a-z]{2,3})?(?:\\.[a-z0-9]{2,5})?$");
    private static final Pattern RESOLUTION = Pattern.compile("(?i)(?<![a-z0-9])(2160p|1080p|720p|480p)(?![a-z0-9])");
    private static final Pattern HDR = Pattern.compile("(?i)(?<![a-z0-9])(?:hdr10|hdr|dolby[ ._-]*vision|dovi)(?![a-z0-9])");
    private static final Pattern YEAR=Pattern.compile("(?:^|[ ._(-])((?:19|20)\\d{2})(?=$|[ ._)-])");
    private static final Set<String> NOISE=Set.of("mkv","mp4","avi","srt","ass","ssa","vtt","1080p","2160p","720p","x264","x265","h264","h265","hevc","aac","dts","truehd","atmos","hdr","10bit");
    public enum Confidence{EXCELLENT,HIGH,MEDIUM,UNCERTAIN}
    public record Result(int score,Confidence confidence,boolean episodeConflict,String evidence){}
    public record EpisodeNumber(int season, int episode) {}

    public static int seasonNumber(String name) {
        String value = name == null ? "" : name;
        Matcher episode = EPISODE.matcher(value);
        if (episode.find()) return Integer.parseInt(episode.group(1) != null ? episode.group(1) : episode.group(2));
        Matcher season = SEASON.matcher(value);
        return season.find() ? Integer.parseInt(season.group(1)) : -1;
    }

    public static EpisodeNumber episodeNumber(String name, int defaultSeason) {
        if (name == null) return null;
        String leaf = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        Matcher explicit = EPISODE.matcher(leaf);
        if (explicit.find()) {
            return new EpisodeNumber(Integer.parseInt(explicit.group(1) != null ? explicit.group(1) : explicit.group(2)),
                    Integer.parseInt(explicit.group(3)));
        }
        Matcher shortName = SHORT_EPISODE.matcher(leaf);
        Matcher numbered = NUMBERED_FILE.matcher(leaf);
        int episode = shortName.find() ? Integer.parseInt(shortName.group(1))
                : numbered.matches() ? Integer.parseInt(numbered.group(1)) : -1;
        int season = seasonNumber(name);
        return episode > 0 ? new EpisodeNumber(season >= 0 ? season : defaultSeason, episode) : null;
    }
    private static Set<String> tokens(String text){Set<String> result=new HashSet<>();for(String token:normalize(text).split(" "))if(token.length()>1&&!NOISE.contains(token))result.add(token);return result;}
    private static String normalize(String text){return text==null?"":text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim().replaceAll(" +"," ");}
    private static String source(String name){String n=normalize(name);if(n.contains("bluray")||n.contains("blu ray"))return "bluray";if(n.contains("web dl")||n.contains("webdl"))return "webdl";if(n.contains("webrip")||n.contains("web rip"))return "webrip";if(n.contains("hdtv"))return "hdtv";return "";}
    private static String group(String name) {
        if (name == null) return "";
        String stem = name.replaceFirst("(?i)\\.(mkv|mp4|srt|ass|ssa|vtt|avi|m4v|ts|webm)$", "");
        int dash = stem.lastIndexOf('-');
        if (dash < 0) return "";
        String suffix = normalize(stem.substring(dash + 1));
        return suffix.matches("[a-z0-9]{2,20}") && !Set.of("dl", "rip", "ray", "web").contains(suffix) ? suffix : "";
    }
    public static Result rank(String filename,String release,boolean identityVerified,int expectedSeason,int expectedEpisode,Double videoFps,Double subtitleFps,Long videoDuration,Long subtitleDuration,int goodVotes,int badVotes){
        EpisodeNumber fromFilename = episodeNumber(filename, expectedSeason);
        if (fromFilename != null && fromFilename.season() >= 0) {
            if (expectedSeason < 0) expectedSeason = fromFilename.season();
            if (expectedEpisode < 0) expectedEpisode = fromFilename.episode();
        }
        int score=identityVerified?30:0;StringBuilder why=new StringBuilder(identityVerified?"identity; ":"identity unconfirmed; ");
        Matcher videoYear=YEAR.matcher(filename==null?"":filename),releaseYear=YEAR.matcher(release==null?"":release);
        if(videoYear.find()&&releaseYear.find()){
            if(!videoYear.group(1).equals(releaseYear.group(1)))return new Result(-500,Confidence.UNCERTAIN,false,"different release year");
            score+=5;why.append("year; ");
        }
        boolean episodeMatched = true;
        if(expectedSeason>=0&&expectedEpisode>=0){
            EpisodeNumber number = episodeNumber(release, expectedSeason);
            int releaseSeason = seasonNumber(release);
            Matcher explicit = EPISODE.matcher(release == null ? "" : release);
            boolean listedEpisodes = false;
            boolean exactEpisode = false;
            while (explicit.find()) {
                listedEpisodes = true;
                int season = Integer.parseInt(explicit.group(1) != null ? explicit.group(1) : explicit.group(2));
                if (season == expectedSeason && Integer.parseInt(explicit.group(3)) == expectedEpisode) {
                    exactEpisode = true;
                    break;
                }
            }
            if (listedEpisodes ? !exactEpisode : (releaseSeason >= 0 && releaseSeason != expectedSeason)
                    || (number != null && number.episode() != expectedEpisode)) {
                return new Result(-1000, Confidence.UNCERTAIN, true, "different season/episode");
            }
            episodeMatched = exactEpisode || number != null;
            if (episodeMatched) { score += 24; why.append("season/episode; "); }
            else if (releaseSeason == expectedSeason) { score += 22; why.append("season pack; "); }
            else why.append("episode unconfirmed; ");
        }
        Set<String> a=tokens(filename),b=tokens(release);int common=0;for(String token:a)if(b.contains(token))common++;
        double overlap=a.isEmpty()?0:(double)common/a.size();score+=(int)Math.round(25*overlap);
        boolean exact=!normalize(filename).isEmpty()&&normalize(filename.replaceAll("(?i)\\.(mkv|mp4|avi)$","")).equals(normalize(release==null?"":release.replaceAll("(?i)\\.(srt|ass|ssa)$","")));
        if(exact){score+=30;why.append("exact release; ");}else if(overlap>0)why.append("release tokens; ");
        String sourceA=source(filename),sourceB=source(release);boolean sameSource=!sourceA.isEmpty()&&sourceA.equals(sourceB);
        if(sameSource){score+=10;why.append("source; ");}else if(!sourceA.isEmpty()&&!sourceB.isEmpty()){score-=15;why.append("different source; ");}
        boolean sameGroup=!group(filename).isEmpty()&&group(filename).equals(group(release));if(sameGroup){score+=35;why.append("release group; ");}
        Matcher videoResolution = RESOLUTION.matcher(filename == null ? "" : filename);
        Matcher subtitleResolution = RESOLUTION.matcher(release == null ? "" : release);
        if (videoResolution.find() && subtitleResolution.find()) {
            if (videoResolution.group(1).equalsIgnoreCase(subtitleResolution.group(1))) {
                score += 22;
                why.append("resolution; ");
            } else score -= 15;
        }
        if (HDR.matcher(filename == null ? "" : filename).find()
                && HDR.matcher(release == null ? "" : release).find()) {
            score += 10;
            why.append("HDR; ");
        }
        boolean timingConflict=false;
        if(videoFps!=null&&subtitleFps!=null){if(Math.abs(videoFps-subtitleFps)<0.05){score+=8;why.append("frame rate; ");}else{timingConflict=true;score-=20;why.append("frame rate mismatch; ");}}
        if(videoDuration!=null&&subtitleDuration!=null){if(Math.abs(videoDuration-subtitleDuration)<2000){score+=8;why.append("duration; ");}else if(Math.abs(videoDuration-subtitleDuration)>30000){timingConflict=true;score-=15;why.append("duration mismatch; ");}}
        if(goodVotes>=3&&goodVotes>badVotes*3)score+=3;
        if(badVotes>goodVotes&&badVotes>=3)score-=5;
        Confidence confidence;
        if(identityVerified&&episodeMatched&&exact&&(sameGroup||sameSource)&&!timingConflict&&score>=85)confidence=Confidence.EXCELLENT;
        else if(identityVerified&&episodeMatched&&overlap>=0.8&&(sameGroup||sameSource)&&!timingConflict&&score>=70)confidence=Confidence.HIGH;
        else if(identityVerified&&episodeMatched&&overlap>=0.4&&score>=40)confidence=Confidence.MEDIUM;
        else confidence=Confidence.UNCERTAIN;
        return new Result(score,confidence,false,why.toString());
    }
}
