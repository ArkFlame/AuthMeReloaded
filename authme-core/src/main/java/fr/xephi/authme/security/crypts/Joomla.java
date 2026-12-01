package fr.xephi.authme.security.crypts;

import fr.xephi.authme.security.HashUtils;
import fr.xephi.authme.security.crypts.description.Recommendation;
import fr.xephi.authme.security.crypts.description.Usage;

import java.util.regex.Pattern;

import static fr.xephi.authme.security.HashUtils.isEqual;

@Recommendation(Usage.ACCEPTABLE)
public class Joomla extends HexSaltedMethod {

    private static final Pattern COLON_SPLITTER = Pattern.compile(":");

    @Override
    public String computeHash(String password, String salt, String name) {
        return HashUtils.md5(password + salt) + ":" + salt;
    }

    @Override
    public boolean comparePassword(String password, HashedPassword hashedPassword, String unusedName) {
        String hash = hashedPassword.getHash();
        if (password == null || password.isEmpty() || hash == null) {
            return false;
        }
        String[] hashParts = COLON_SPLITTER.split(hash);
        return hashParts.length == 2 && isEqual(hash, computeHash(password, hashParts[1], null));
    }

    @Override
    public int getSaltLength() {
        return 32;
    }

}
