package com.taskmanager.api.service;

import com.taskmanager.api.dto.LoginRequest;
import com.taskmanager.api.dto.LoginResponse;
import com.taskmanager.api.dto.RegisterRequest;
import com.taskmanager.api.dto.UserResponse;
import com.taskmanager.api.entity.User;
import com.taskmanager.api.exception.ConflictException;
import com.taskmanager.api.exception.UnauthorizedException;
import com.taskmanager.api.mapper.UserMapper;
import com.taskmanager.api.repository.UserRepository;
import com.taskmanager.api.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registration and login (spec FR-01, FR-02). */
@Service
public class AuthService {

	static final String EMAIL_TAKEN = "Email is already registered";

	static final String INVALID_CREDENTIALS = "Invalid email or password";

	private static final int BCRYPT_MAX_BYTES = 72;

	private final UserRepository users;

	private final PasswordEncoder passwordEncoder;

	private final JwtService jwtService;

	private final UserMapper userMapper;

	/**
	 * Hash checked when the email is unknown, so that "no such user" takes as long as
	 * "wrong password" and response times don't reveal which emails are registered.
	 */
	private final String dummyHash;

	public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService,
			UserMapper userMapper) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
		this.userMapper = userMapper;
		this.dummyHash = passwordEncoder.encode("timing-equalizer-not-a-real-password");
	}

	@Transactional
	public UserResponse register(RegisterRequest request) {
		if (users.existsByEmail(request.email())) {
			throw new ConflictException(EMAIL_TAKEN);
		}
		User user = new User(request.name(), request.email(), passwordEncoder.encode(request.password()));
		try {
			return userMapper.toResponse(users.saveAndFlush(user));
		}
		catch (DataIntegrityViolationException ex) {
			// Two registrations with the same email at the same time: the unique constraint decides.
			if (String.valueOf(ex.getMessage()).contains("uq_users_email")) {
				throw new ConflictException(EMAIL_TAKEN);
			}
			throw ex;
		}
	}

	/** Unknown email and wrong password get the same 401, so the API doesn't reveal registered emails. */
	@Transactional(readOnly = true)
	public LoginResponse login(LoginRequest request) {
		Optional<User> user = users.findByEmail(request.email());
		// Registration never accepts a password over 72 bytes, so such a password can't match;
		// it's rejected without calling BCrypt, which refuses inputs that long.
		boolean passwordFits = request.password().getBytes(StandardCharsets.UTF_8).length <= BCRYPT_MAX_BYTES;
		String hash = user.map(User::getPasswordHash).orElse(dummyHash);
		boolean matches = passwordFits && passwordEncoder.matches(request.password(), hash);
		if (user.isEmpty() || !matches) {
			throw new UnauthorizedException(INVALID_CREDENTIALS);
		}
		JwtService.IssuedToken token = jwtService.issue(user.get());
		return LoginResponse.bearer(token.value(), token.expiresInSeconds(), userMapper.toResponse(user.get()));
	}

}
